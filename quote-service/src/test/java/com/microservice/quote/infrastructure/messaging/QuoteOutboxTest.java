package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.PostgresTestDatabase;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import io.r2dbc.spi.ConnectionFactory;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Transactional Outbox de cotizaciones: el publicador guarda el evento en la base y el relay lo envía a Kafka.
 * La base es PostgreSQL real (Testcontainers); Kafka es un doble de prueba para simular envíos correctos y caídas.
 */
@DisplayName("Outbox de cotizaciones")
class QuoteOutboxTest {

    private static final String TOPIC = "test.quotes";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);

    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

    private DatabaseClient database;
    private QuoteOutboxPublisher publisher;
    private QuoteOutboxRelay relay;
    private TransactionalOperator transaction;
    private MessagingProperties properties;

    /** Una copia del relay, como si fuera otra réplica del servicio sobre la misma base. */
    private QuoteOutboxRelay relay(KafkaTemplate<String, String> kafkaTemplate) {
        return new QuoteOutboxRelay(database, kafkaTemplate, properties, CLOCK,
                new OutboxTracing(Tracer.NOOP, Propagator.NOOP), meters, transaction);
    }

    @BeforeEach
    void setUp() {
        ConnectionFactory factory = PostgresTestDatabase.freshWithSchema("outbox").connectionFactory();
        database = DatabaseClient.create(factory);
        transaction = TransactionalOperator.create(new R2dbcTransactionManager(factory));
        OutboxTracing noTracing = new OutboxTracing(Tracer.NOOP, Propagator.NOOP);
        publisher = new QuoteOutboxPublisher(database, mapper, noTracing);
        MessagingProperties properties = new MessagingProperties("test.products", "test.products.DLT", TOPIC, 1,
                new MessagingProperties.Retry(100, 1), new MessagingProperties.Relay(true, 10, java.time.Duration.ofDays(7)));
        this.properties = properties;
        relay = relay(kafka);
    }

    private static QuoteCreatedEvent event(String quoteId) {
        return new QuoteCreatedEvent("evt-" + quoteId, quoteId, 3L, "ELE-03", Category.ELECTRONICA, 12,
                CustomerType.FRECUENTE, new BigDecimal("90.25"), new BigDecimal("1083.00"), "analista",
                LocalDateTime.of(2026, 12, 14, 9, 0));
    }

    @SuppressWarnings("unchecked")
    private void kafkaAccepts() {
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
    }

    private long pending() {
        return database.sql("SELECT COUNT(*) AS n FROM quote_outbox WHERE published_at IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
    }

    @SuppressWarnings("unchecked")
    private List<ProducerRecord<String, String>> sentRecords(int expected) {
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka, times(expected)).send(sent.capture());
        return sent.getAllValues();
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    @Test
    void publishesPendingEventsInOrderAndOnlyOnce() throws Exception {
        kafkaAccepts();
        StepVerifier.create(publisher.publish(event("q-1")).then(publisher.publish(event("q-2")))).verifyComplete();
        assertThat(pending()).isEqualTo(2);

        StepVerifier.create(relay.relayOnce()).expectNext(2L).verifyComplete();
        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();

        List<ProducerRecord<String, String>> sent = sentRecords(2);
        assertThat(sent).extracting(ProducerRecord::key).containsExactly("q-1", "q-2");
        ProducerRecord<String, String> first = sent.get(0);
        assertThat(first.topic()).isEqualTo(TOPIC);
        assertThat(header(first, "eventType")).isEqualTo(QuoteOutboxPublisher.EVENT_TYPE);
        assertThat(header(first, "eventId")).isEqualTo("evt-q-1");
        JsonNode payload = mapper.readTree(first.value());
        assertThat(payload.get("quoteId").asText()).isEqualTo("q-1");
        assertThat(payload.get("total").decimalValue()).isEqualByComparingTo("1083.00");
        assertThat(pending()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenKafkaIsDownTheEventStaysPendingAndIsSentLater() {
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker caído")))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
        StepVerifier.create(publisher.publish(event("q-1"))).verifyComplete();

        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();
        assertThat(pending()).isEqualTo(1);
        assertThat(meters.get("tienda.outbox.failures").counter().count()).isEqualTo(1);

        StepVerifier.create(relay.relayOnce()).expectNext(1L).verifyComplete();
        assertThat(pending()).isZero();
        assertThat(meters.get("tienda.outbox.published").counter().count()).isEqualTo(1);
    }

    @Test
    void theSameEventCannotBeStoredTwice() {
        StepVerifier.create(publisher.publish(event("q-1")).then(publisher.publish(event("q-1"))))
                .expectError()
                .verify();
        assertThat(pending()).isEqualTo(1);
    }

    /**
     * Dos réplicas a la vez: A reserva las cotizaciones 1–20 y se queda "trabada" enviando; B debe saltarlas sin
     * esperar y publicar las 21–40. Cada cotización sale exactamente una vez.
     */
    @Test
    @SuppressWarnings("unchecked")
    void twoReplicasNeverPublishTheSameQuote() throws Exception {
        for (int i = 1; i <= 40; i++) {
            publisher.publish(event("q-" + i)).block();
        }
        properties = new MessagingProperties("test.products", "test.products.DLT", TOPIC, 1,
                new MessagingProperties.Retry(100, 1), new MessagingProperties.Relay(true, 20, java.time.Duration.ofDays(7)));
        Set<String> sentByA = ConcurrentHashMap.newKeySet();
        Set<String> sentByB = ConcurrentHashMap.newKeySet();
        CountDownLatch aIsSending = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        KafkaTemplate<String, String> kafkaA = mock(KafkaTemplate.class);
        when(kafkaA.send(any(ProducerRecord.class))).thenAnswer(invocation -> {
            aIsSending.countDown();
            assertThat(releaseA.await(20, TimeUnit.SECONDS)).isTrue();
            sentByA.add(((ProducerRecord<String, String>) invocation.getArgument(0)).key());
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });
        KafkaTemplate<String, String> kafkaB = mock(KafkaTemplate.class);
        when(kafkaB.send(any(ProducerRecord.class))).thenAnswer(invocation -> {
            sentByB.add(((ProducerRecord<String, String>) invocation.getArgument(0)).key());
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });

        CompletableFuture<Long> replicaA = relay(kafkaA).relayOnce().subscribeOn(Schedulers.boundedElastic()).toFuture();
        assertThat(aIsSending.await(20, TimeUnit.SECONDS)).as("la réplica A reservó su lote").isTrue();
        Long publishedByB = relay(kafkaB).relayOnce().block(java.time.Duration.ofSeconds(20));
        releaseA.countDown();

        assertThat(replicaA.get(20, TimeUnit.SECONDS)).isEqualTo(20);
        assertThat(publishedByB).isEqualTo(20);
        assertThat(sentByA).isEqualTo(keys(1, 20));
        assertThat(sentByB).isEqualTo(keys(21, 40));
        assertThat(pending()).isZero();
    }

    private static Set<String> keys(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(i -> "q-" + i).collect(Collectors.toSet());
    }

    @Test
    void cleanupDeletesOnlyQuotesPublishedBeforeTheRetention() {
        kafkaAccepts();
        publisher.publish(event("q-1")).then(publisher.publish(event("q-2"))).block();
        relay.relayOnce().block();
        // q-1 se publicó hace 8 días (más que la retención de 7); q-2 recién
        database.sql("UPDATE quote_outbox SET published_at = :old WHERE aggregate_id = 'q-1'")
                .bind("old", LocalDateTime.now(CLOCK).minusDays(8)).fetch().rowsUpdated().block();

        StepVerifier.create(relay.deletePublished()).expectNext(1L).verifyComplete();
        relay.cleanUpPublished();
        assertThat(database.sql("SELECT aggregate_id FROM quote_outbox").map(row -> row.get("aggregate_id", String.class))
                .all().collectList().block()).containsExactly("q-2");
    }

    @Test
    void ifTheDatabaseIsDownThePassFailsQuietlyAndIsRetriedLater() {
        // Base inalcanzable: el relay no se cae, registra el fallo y lo intenta en la próxima pasada
        ConnectionFactory unreachable = io.r2dbc.spi.ConnectionFactories.get("r2dbc:postgresql://user:pass@127.0.0.1:1/nada");
        QuoteOutboxRelay broken = new QuoteOutboxRelay(DatabaseClient.create(unreachable), kafka, properties, CLOCK,
                new OutboxTracing(Tracer.NOOP, Propagator.NOOP), meters,
                TransactionalOperator.create(new R2dbcTransactionManager(unreachable)));

        StepVerifier.create(broken.relayOnce()).expectNext(0L).verifyComplete();
        StepVerifier.create(broken.deletePublished()).expectNext(0L).verifyComplete();
        assertThat(meters.get("tienda.outbox.failures").counter().count()).isEqualTo(1);
    }
}
