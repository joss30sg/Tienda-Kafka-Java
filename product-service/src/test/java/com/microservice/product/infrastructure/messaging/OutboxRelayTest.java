package com.microservice.product.infrastructure.messaging;

import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Relay del outbox cuando Kafka falla: el evento no se pierde ni se marca como enviado, y sale en el siguiente
 * intento. La base es H2 real con el esquema del servicio; Kafka es un doble de prueba.
 */
@DisplayName("OutboxRelay · Kafka no disponible")
class OutboxRelayTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private DatabaseClient database;
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        ConnectionFactory factory = ConnectionFactories.get(
                "r2dbc:h2:mem:///relay-" + UUID.randomUUID() + "?options=DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).populate(factory).block();
        database = DatabaseClient.create(factory);
        relay = new OutboxRelay(database, kafka,
                new MessagingProperties("test.products", 1, new MessagingProperties.Relay(true, 10)), FIXED_CLOCK);

        database.sql("INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at) "
                        + "VALUES ('evt-1', 1, 'CREATED', '{}', :createdAt)")
                .bind("createdAt", LocalDateTime.of(2026, 1, 1, 9, 0))
                .fetch().rowsUpdated().block();
    }

    private long pending() {
        return database.sql("SELECT COUNT(*) AS n FROM product_outbox WHERE published_at IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theEventStaysPendingUntilKafkaComesBack() {
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker caído")))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        StepVerifier.create(relay.relayOnce()).expectNext(0L).verifyComplete();
        assertThat(pending()).isEqualTo(1);

        relay.publishPending();
        assertThat(pending()).isZero();
    }
}
