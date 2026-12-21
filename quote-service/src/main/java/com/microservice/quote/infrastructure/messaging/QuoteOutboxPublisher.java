package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.port.QuoteEventPublisher;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Guarda el evento en {@code quote_outbox} con la misma transacción que la cotización (Transactional Outbox),
 * junto con el {@code traceparent} de la petición para que la traza continúe al publicarlo (ver {@link OutboxTracing}).
 */
@Component
public class QuoteOutboxPublisher implements QuoteEventPublisher {

    static final String EVENT_TYPE = "QUOTE_CREATED";

    private static final String INSERT = "INSERT INTO quote_outbox "
            + "(event_id, aggregate_id, event_type, payload, created_at, traceparent) "
            + "VALUES (:eventId, :aggregateId, :eventType, :payload, :createdAt, :traceparent)";

    private final DatabaseClient database;
    private final ObjectMapper mapper;
    private final OutboxTracing tracing;

    public QuoteOutboxPublisher(DatabaseClient database, ObjectMapper mapper, OutboxTracing tracing) {
        this.database = database;
        this.mapper = mapper;
        this.tracing = tracing;
    }

    @Override
    public Mono<Void> publish(QuoteCreatedEvent event) {
        return Mono.zip(Mono.fromCallable(() -> mapper.writeValueAsString(event)), tracing.traceparent())
                .flatMap(payloadAndTrace -> insert(event, payloadAndTrace.getT1(), payloadAndTrace.getT2()))
                .then();
    }

    private Mono<Long> insert(QuoteCreatedEvent event, String payload, Optional<String> traceparent) {
        DatabaseClient.GenericExecuteSpec spec = database.sql(INSERT)
                .bind("eventId", event.eventId())
                .bind("aggregateId", event.quoteId())
                .bind("eventType", EVENT_TYPE)
                .bind("payload", payload)
                .bind("createdAt", event.occurredAt());
        spec = traceparent.isPresent()
                ? spec.bind("traceparent", traceparent.get())
                : spec.bindNull("traceparent", String.class);
        return spec.fetch().rowsUpdated();
    }
}
