package com.microservice.product.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.port.ProductEventPublisher;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Patrón Transactional Outbox: en lugar de enviar a Kafka (que podría fallar después de guardar),
 * el evento se inserta en {@code product_outbox} con la misma conexión y transacción que el cambio
 * del producto. Si la transacción se revierte, el evento tampoco existe. {@link OutboxRelay} lo publica después.
 */
@Component
public class OutboxProductEventPublisher implements ProductEventPublisher {

    private static final String INSERT = """
            INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at)
            VALUES (:eventId, :aggregateId, :eventType, :payload, :createdAt)
            """;

    private final DatabaseClient database;
    private final ObjectMapper mapper;

    public OutboxProductEventPublisher(DatabaseClient database, ObjectMapper mapper) {
        this.database = database;
        this.mapper = mapper;
    }

    @Override
    public Mono<Void> publish(ProductEvent event) {
        return Mono.fromCallable(() -> mapper.writeValueAsString(event))
                .flatMap(payload -> database.sql(INSERT)
                        .bind("eventId", event.eventId())
                        .bind("aggregateId", event.productId())
                        .bind("eventType", event.type().name())
                        .bind("payload", payload)
                        .bind("createdAt", event.occurredAt())
                        .fetch()
                        .rowsUpdated())
                .then();
    }
}
