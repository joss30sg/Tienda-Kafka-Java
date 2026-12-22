package com.microservice.product.infrastructure.messaging;

import com.microservice.product.PostgresTestDatabase;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import io.r2dbc.spi.ConnectionFactory;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Relay del outbox contra PostgreSQL real (Testcontainers): Kafka caído, varias copias del servicio a la vez y
 * limpieza de eventos antiguos. Kafka es un doble de prueba.
 */
@DisplayName("OutboxRelay · Kafka caído, varias instancias y limpieza")
class OutboxRelayTest {

    private static final LocalDateTime NOW = LocalDateTime.now(FIXED_CLOCK);

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private DatabaseClient database;
    private TransactionalOperator transaction;

    @BeforeEach
    void setUp() {
        ConnectionFactory factory = PostgresTestDatabase.freshWithSchema("relay").connectionFactory();
        database = DatabaseClient.create(factory);
        transaction = TransactionalOperator.create(new R2dbcTransactionManager(factory));
    }

    /** Una copia del relay, como si fuera otra réplica del servicio sobre la misma base. */
    private OutboxRelay relay(KafkaTemplate<String, String> kafka, int batchSize) {
        return new OutboxRelay(database, kafka,
                new MessagingProperties("test.products", 1, new MessagingProperties.Relay(true, batchSize, Duration.ofDays(7))),
                FIXED_CLOCK, new OutboxTracing(Tracer.NOOP, Propagator.NOOP), meters, transaction);
    }

    private void insertEvents(int count) {
        IntStream.rangeClosed(1, count).forEach(i -> database.sql(
                        "INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at) "
                                + "VALUES (:eventId, :aggregateId, 'CREATED', '{}', :createdAt)")
                .bind("eventId", "evt-" + i)
                .bind("aggregateId", (long) i)
                .bind("createdAt", NOW)
                .fetch().rowsUpdated().block());
    }

    private long pending() {
        return database.sql("SELECT COUNT(*) AS n FROM product_outbox WHERE published_at IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
    }

    private double counter(String name) {
        return meters.get(name).counter().count();
    }

    private static String eventId(ProducerRecord<String, String> record) {
        return new String(record.headers().lastHeader("eventId").value(), StandardCharsets.UTF_8);
    }

    private static Set<String> ids(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(i -> "evt-" + i).collect(Collectors.toSet());
    }

    @Test
    @SuppressWarnings("unchecked")
    void theEventStaysPendingUntilKafkaComesBack() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker caído")))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
        insertEvents(1);
        OutboxRelay relay = relay(kafka, 10);

        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();
        assertThat(pending()).isEqualTo(1);
        assertThat(counter("tienda.outbox.failures")).isEqualTo(1);
        assertThat(counter("tienda.outbox.published")).isZero();

        relay.publishPending();
        assertThat(pending()).isZero();
        assertThat(counter("tienda.outbox.published")).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void whenKafkaFailsMidBatchWhatWasAlreadySentStaysPublished() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker caído")));
        insertEvents(3);

        // El primero sale; el segundo falla: el primero queda publicado y los otros dos esperan la próxima pasada
        StepVerifier.create(relay(kafka, 10).relayOnce()).expectNext(1L).verifyComplete();
        assertThat(pending()).isEqualTo(2);
    }

    /**
     * Dos réplicas del servicio a la vez. La réplica A reserva los eventos 1–50 y se queda "trabada" enviando.
     * Mientras tanto la réplica B corre: debe saltar lo que A reservó (sin esperarla) y publicar los eventos 51–100.
     * Al final cada evento salió exactamente una vez. Sin SKIP LOCKED, B esperaría a A o publicaría duplicados.
     */
    @Test
    @SuppressWarnings("unchecked")
    void twoReplicasNeverPublishTheSameEvent() throws Exception {
        insertEvents(100);
        Set<String> sentByA = ConcurrentHashMap.newKeySet();
        Set<String> sentByB = ConcurrentHashMap.newKeySet();
        CountDownLatch aIsSending = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);

        KafkaTemplate<String, String> kafkaA = mock(KafkaTemplate.class);
        when(kafkaA.send(any(ProducerRecord.class))).thenAnswer(invocation -> {
            aIsSending.countDown();
            assertThat(releaseA.await(20, TimeUnit.SECONDS)).isTrue();
            sentByA.add(eventId(invocation.getArgument(0)));
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });
        KafkaTemplate<String, String> kafkaB = mock(KafkaTemplate.class);
        when(kafkaB.send(any(ProducerRecord.class))).thenAnswer(invocation -> {
            sentByB.add(eventId(invocation.getArgument(0)));
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });

        CompletableFuture<Long> replicaA = relay(kafkaA, 50).relayOnce()
                .subscribeOn(Schedulers.boundedElastic()).toFuture();
        assertThat(aIsSending.await(20, TimeUnit.SECONDS)).as("la réplica A reservó su lote").isTrue();

        // B no se bloquea esperando a A: salta sus filas reservadas y toma las siguientes
        Long publishedByB = relay(kafkaB, 50).relayOnce().block(Duration.ofSeconds(20));
        releaseA.countDown();
        Long publishedByA = replicaA.get(20, TimeUnit.SECONDS);

        assertThat(publishedByA).isEqualTo(50);
        assertThat(publishedByB).isEqualTo(50);
        assertThat(sentByA).isEqualTo(ids(1, 50));
        assertThat(sentByB).isEqualTo(ids(51, 100));
        assertThat(pending()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void cleanupDeletesOnlyEventsPublishedBeforeTheRetention() {
        List.of(NOW.minusDays(8), NOW.minusDays(1)).forEach(publishedAt -> database.sql(
                        "INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at, published_at) "
                                + "VALUES (:eventId, 1, 'CREATED', '{}', :createdAt, :publishedAt)")
                .bind("eventId", "evt-" + publishedAt.toLocalDate())
                .bind("createdAt", publishedAt)
                .bind("publishedAt", publishedAt)
                .fetch().rowsUpdated().block());
        insertEvents(1);
        OutboxRelay relay = relay(mock(KafkaTemplate.class), 10);

        // Retención de 7 días: solo se borra el publicado hace 8; el de ayer y el pendiente se quedan
        StepVerifier.create(relay.deletePublished()).expectNext(1L).verifyComplete();
        assertThat(database.sql("SELECT COUNT(*) AS n FROM product_outbox").map(row -> row.get("n", Long.class))
                .one().block()).isEqualTo(2);
        assertThat(pending()).isEqualTo(1);

        relay.cleanUpPublished();
        assertThat(database.sql("SELECT COUNT(*) AS n FROM product_outbox").map(row -> row.get("n", Long.class))
                .one().block()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ifTheDatabaseIsDownThePassFailsQuietlyAndIsRetriedLater() {
        // Base inalcanzable: el relay no se cae, registra el fallo y lo intenta en la próxima pasada
        ConnectionFactory unreachable = io.r2dbc.spi.ConnectionFactories.get("r2dbc:postgresql://user:pass@127.0.0.1:1/nada");
        OutboxRelay relay = new OutboxRelay(DatabaseClient.create(unreachable), mock(KafkaTemplate.class),
                new MessagingProperties("test.products", 1, new MessagingProperties.Relay(true, 10, Duration.ofDays(7))),
                FIXED_CLOCK, new OutboxTracing(Tracer.NOOP, Propagator.NOOP), meters,
                TransactionalOperator.create(new R2dbcTransactionManager(unreachable)));

        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();
        StepVerifier.create(relay.deletePublished()).expectNext(0L).verifyComplete();
        assertThat(counter("tienda.outbox.failures")).isEqualTo(1);
    }
}
