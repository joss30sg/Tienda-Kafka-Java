package com.microservice.product.infrastructure.messaging;

import com.microservice.product.PostgresTestDatabase;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;

import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Relay del outbox cuando Kafka falla: el evento no se pierde ni se marca como enviado, y sale en el siguiente
 * intento. La base es PostgreSQL real (Testcontainers) con el esquema del servicio; Kafka es un doble de prueba.
 */
@DisplayName("OutboxRelay · Kafka no disponible")
class OutboxRelayTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private DatabaseClient database;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        database = PostgresTestDatabase.freshWithSchema("relay").client();
        relay = new OutboxRelay(database, kafka,
                new MessagingProperties("test.products", 1, new MessagingProperties.Relay(true, 10)), FIXED_CLOCK,
                new OutboxTracing(Tracer.NOOP, Propagator.NOOP), meters);

        database.sql("INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at) "
                        + "VALUES ('evt-1', 1, 'CREATED', '{}', :createdAt)")
                .bind("createdAt", LocalDateTime.of(2026, 1, 1, 9, 0))
                .fetch().rowsUpdated().block();
    }

    private long pending() {
        return database.sql("SELECT COUNT(*) AS n FROM product_outbox WHERE published_at IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
    }

    private double counter(String name) {
        return meters.get(name).counter().count();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theEventStaysPendingUntilKafkaComesBack() {
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker caído")))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();
        assertThat(pending()).isEqualTo(1);
        assertThat(counter("tienda.outbox.failures")).isEqualTo(1);
        assertThat(counter("tienda.outbox.published")).isZero();

        relay.publishPending();
        assertThat(pending()).isZero();
        assertThat(counter("tienda.outbox.published")).isEqualTo(1);
    }
}
