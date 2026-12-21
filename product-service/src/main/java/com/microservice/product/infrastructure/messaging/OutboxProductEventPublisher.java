package com.microservice.product.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.port.ProductEventPublisher;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Patrón Transactional Outbox: en lugar de enviar a Kafka (que podría fallar después de guardar),
 * el evento se inserta en {@code product_outbox} con la misma conexión y transacción que el cambio
 * del producto. Si la transacción se revierte, el evento tampoco existe. {@link OutboxRelay} lo publica después.
 *
 * <p>También guarda el {@code traceparent} de la petición, para que la traza continúe cuando el relay publique
 * el evento (ver {@link OutboxTracing}).</p>
 */
@Component
public class OutboxProductEventPublisher implements ProductEventPublisher {

    private static final String INSERT = """
            INSERT INTO product_outbox (event_id, aggregate_id, event_type, payload, created_at, traceparent)
            VALUES (:eventId, :aggregateId, :eventType, :payload, :createdAt, :traceparent)
            """;

    private final DatabaseClient database;
    private final ObjectMapper mapper;
    private final OutboxTracing tracing;

    public OutboxProductEventPublisher(DatabaseClient database, ObjectMapper mapper, OutboxTracing tracing) {
        this.database = database;
        this.mapper = mapper;
        this.tracing = tracing;
    }

    @Override
    public Mono<Void> publish(ProductEvent event) {
        return Mono.zip(Mono.fromCallable(() -> mapper.writeValueAsString(event)), tracing.traceparent())
                .flatMap(payloadAndTrace -> insert(event, payloadAndTrace.getT1(), payloadAndTrace.getT2()))
                .then();
    }

    private Mono<Long> insert(ProductEvent event, String payload, Optional<String> traceparent) {
        DatabaseClient.GenericExecuteSpec spec = database.sql(INSERT)
                .bind("eventId", event.eventId())
                .bind("aggregateId", event.productId())
                .bind("eventType", event.type().name())
                .bind("payload", payload)
                .bind("createdAt", event.occurredAt());
        spec = traceparent.isPresent()
                ? spec.bind("traceparent", traceparent.get())
                : spec.bindNull("traceparent", String.class);
        return spec.fetch().rowsUpdated();
    }
}
