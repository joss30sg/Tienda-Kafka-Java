package com.microservice.product.infrastructure.messaging;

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

/**
 * Envía a Kafka los eventos pendientes de {@code product_outbox}, en orden, y los marca como publicados.
 *
 * <p>Garantía "al menos una vez": si el proceso cae entre el envío y la marca, el evento se reenvía en la
 * siguiente pasada. Por eso cada evento lleva un {@code eventId} y la versión del producto, y el consumidor es
 * idempotente. Si Kafka no está disponible, la pasada se detiene en el primer error y se reintenta después,
 * sin perder ni desordenar eventos.</p>
 */
@Component
@ConditionalOnProperty(prefix = "app.messaging.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    static final String EVENT_TYPE_HEADER = "eventType";
    static final String EVENT_ID_HEADER = "eventId";

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final String SELECT_PENDING = """
            SELECT id, event_id, aggregate_id, event_type, payload, traceparent
            FROM product_outbox
            WHERE published_at IS NULL
            ORDER BY id
            LIMIT :limit
            """;
    private static final String MARK_PUBLISHED = "UPDATE product_outbox SET published_at = :now WHERE id = :id";

    private final DatabaseClient database;
    private final KafkaTemplate<String, String> kafka;
    private final MessagingProperties properties;
    private final Clock clock;
    private final OutboxTracing tracing;
    /** Métricas para Grafana: eventos enviados a Kafka y pasadas que fallaron (Kafka caído). */
    private final Counter published;
    private final Counter failures;

    public OutboxRelay(DatabaseClient database, KafkaTemplate<String, String> kafka,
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

    /** Una pasada: devuelve cuántos eventos quedaron publicados. */
    public Mono<Long> relayOnce() {
        return database.sql(SELECT_PENDING)
                .bind("limit", properties.relay().batchSize())
                .map((row, metadata) -> new PendingEvent(
                        row.get("id", Long.class),
                        row.get("event_id", String.class),
                        row.get("aggregate_id", Long.class),
                        row.get("event_type", String.class),
                        row.get("payload", String.class),
                        row.get("traceparent", String.class)))
                .all()
                // concatMap: uno tras otro, en el orden del outbox; si uno falla, los siguientes esperan
                .concatMap(event -> send(event).then(markPublished(event.id())).doOnSuccess(done -> published.increment())
                        .thenReturn(event))
                .count()
                .doOnNext(sent -> {
                    if (sent > 0) {
                        log.info("[OUTBOX] {} evento(s) publicados en {}", sent, properties.productsTopic());
                    }
                })
                .onErrorResume(error -> {
                    failures.increment();
                    log.warn("[OUTBOX] Kafka no disponible, se reintentará: {}", error.getMessage());
                    return Mono.just(0L);
                });
    }

    private Mono<Void> send(PendingEvent event) {
        ProducerRecord<String, String> message = new ProducerRecord<>(
                properties.productsTopic(), String.valueOf(event.aggregateId()), event.payload());
        message.headers().add(EVENT_TYPE_HEADER, event.eventType().getBytes(StandardCharsets.UTF_8));
        message.headers().add(EVENT_ID_HEADER, event.eventId().getBytes(StandardCharsets.UTF_8));
        // La traza de la petición original continúa en el mensaje (ver OutboxTracing)
        return tracing.publish(event.traceparent(), message, () -> Mono.fromFuture(() -> kafka.send(message))).then();
    }

    private Mono<Void> markPublished(Long id) {
        return database.sql(MARK_PUBLISHED)
                .bind("now", LocalDateTime.now(clock))
                .bind("id", id)
                .fetch()
                .rowsUpdated()
                .then();
    }

    private record PendingEvent(Long id, String eventId, Long aggregateId, String eventType, String payload,
                                String traceparent) {
    }
}
