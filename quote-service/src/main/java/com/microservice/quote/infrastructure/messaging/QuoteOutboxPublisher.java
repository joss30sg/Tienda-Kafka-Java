package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.port.QuoteEventPublisher;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Guarda el evento en {@code quote_outbox} con la misma transacción que la cotización (Transactional Outbox). */
@Component
public class QuoteOutboxPublisher implements QuoteEventPublisher {

    static final String EVENT_TYPE = "QUOTE_CREATED";

    private final DatabaseClient database;
    private final ObjectMapper mapper;

    public QuoteOutboxPublisher(DatabaseClient database, ObjectMapper mapper) {
        this.database = database;
        this.mapper = mapper;
    }

    @Override
    public Mono<Void> publish(QuoteCreatedEvent event) {
        return Mono.fromCallable(() -> mapper.writeValueAsString(event))
                .flatMap(payload -> database.sql("INSERT INTO quote_outbox (event_id, aggregate_id, event_type, payload, created_at) "
                                + "VALUES (:eventId, :aggregateId, :eventType, :payload, :createdAt)")
                        .bind("eventId", event.eventId())
                        .bind("aggregateId", event.quoteId())
                        .bind("eventType", EVENT_TYPE)
                        .bind("payload", payload)
                        .bind("createdAt", event.occurredAt())
                        .fetch()
                        .rowsUpdated())
                .then();
    }
}
