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
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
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

    @BeforeEach
    void setUp() {
        database = PostgresTestDatabase.freshWithSchema("outbox").client();
        OutboxTracing noTracing = new OutboxTracing(Tracer.NOOP, Propagator.NOOP);
        publisher = new QuoteOutboxPublisher(database, mapper, noTracing);
        MessagingProperties properties = new MessagingProperties("test.products", "test.products.DLT", TOPIC, 1,
                new MessagingProperties.Retry(100, 1), new MessagingProperties.Relay(true, 10));
        relay = new QuoteOutboxRelay(database, kafka, properties, CLOCK, noTracing, meters);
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
}
