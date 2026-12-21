package com.microservice.quote.infrastructure.messaging;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/** Publica en Kafka, en orden, los eventos pendientes de {@code quote_outbox} ("al menos una vez"). */
@Component
@ConditionalOnProperty(prefix = "app.messaging.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
public class QuoteOutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(QuoteOutboxRelay.class);

    private final DatabaseClient database;
    private final KafkaTemplate<String, String> kafka;
    private final MessagingProperties properties;
    private final Clock clock;
    private final OutboxTracing tracing;
    /** Métricas para Grafana: eventos enviados a Kafka y pasadas que fallaron (Kafka caído). */
    private final Counter published;
    private final Counter failures;

    public QuoteOutboxRelay(DatabaseClient database, KafkaTemplate<String, String> kafka,
                            MessagingProperties properties, Clock clock, OutboxTracing tracing, MeterRegistry meters) {
        this.database = database;
        this.kafka = kafka;
        this.properties = properties;
        this.clock = clock;
        this.tracing = tracing;
        this.published = Counter.builder("tienda.outbox.published")
                .description("Eventos del outbox publicados en Kafka").register(meters);
        this.failures = Counter.builder("tienda.outbox.failures")
                .description("Pasadas del relay que fallaron porque Kafka no respondió").register(meters);
    }

    @Scheduled(fixedDelayString = "${app.messaging.relay.interval-ms:1000}")
    public void publishPending() {
        relayOnce().block(Duration.ofSeconds(30));
    }

    public Mono<Long> relayOnce() {
        return database.sql("SELECT id, event_id, aggregate_id, event_type, payload, traceparent FROM quote_outbox "
                        + "WHERE published_at IS NULL ORDER BY id LIMIT :limit")
                .bind("limit", properties.relay().batchSize())
                .map((row, metadata) -> new PendingEvent(
                        row.get("id", Long.class),
                        row.get("event_id", String.class),
                        row.get("aggregate_id", String.class),
                        row.get("event_type", String.class),
                        row.get("payload", String.class),
                        row.get("traceparent", String.class)))
                .all()
                .concatMap(event -> send(event).then(markPublished(event.id())).doOnSuccess(done -> published.increment())
                        .thenReturn(event))
                .count()
                .doOnNext(sent -> {
                    if (sent > 0) {
                        log.info("[OUTBOX] {} cotización(es) publicadas en {}", sent, properties.quotesTopic());
                    }
                })
                .onErrorResume(error -> {
                    failures.increment();
                    log.warn("[OUTBOX] Kafka no disponible, se reintentará: {}", error.getMessage());
                    return Mono.just(0L);
                });
    }

    private Mono<Void> send(PendingEvent event) {
        ProducerRecord<String, String> message =
                new ProducerRecord<>(properties.quotesTopic(), event.aggregateId(), event.payload());
        message.headers().add("eventType", event.eventType().getBytes(StandardCharsets.UTF_8));
        message.headers().add("eventId", event.eventId().getBytes(StandardCharsets.UTF_8));
        // La traza de la petición original continúa en el mensaje (ver OutboxTracing)
        return tracing.publish(event.traceparent(), message, () -> Mono.fromFuture(() -> kafka.send(message))).then();
    }

    private Mono<Void> markPublished(Long id) {
        return database.sql("UPDATE quote_outbox SET published_at = :now WHERE id = :id")
                .bind("now", LocalDateTime.now(clock))
                .bind("id", id)
                .fetch()
                .rowsUpdated()
                .then();
    }

    private record PendingEvent(Long id, String eventId, String aggregateId, String eventType, String payload,
                                String traceparent) {
    }
}
