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
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Envía a Kafka los eventos pendientes de {@code product_outbox} y los marca como publicados.
 *
 * <p><b>Varias copias del servicio a la vez.</b> Cada pasada "reserva" sus eventos con
 * {@code SELECT … FOR UPDATE SKIP LOCKED} dentro de una transacción: las filas que toma quedan bloqueadas y las
 * demás copias las saltan y toman otras. Así ningún evento se publica dos veces, aunque haya varias réplicas.
 * Las reservas se liberan solas al terminar la transacción.</p>
 *
 * <p><b>Orden.</b> Con una sola copia, los eventos salen en el orden del outbox. Con varias, dos eventos de un
 * mismo producto podrían salir en otro orden; no es un problema porque el consumidor aplica solo versiones más
 * nuevas (un evento atrasado se descarta).</p>
 *
 * <p><b>Garantía "al menos una vez".</b> Si el proceso cae entre el envío y la marca, el evento se reenvía en la
 * siguiente pasada; el consumidor es idempotente. Si Kafka no responde, la pasada se detiene en el primer error,
 * guarda lo que ya se publicó y el resto se reintenta después.</p>
 */
@Component
@ConditionalOnProperty(prefix = "app.messaging.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    static final String EVENT_TYPE_HEADER = "eventType";
    static final String EVENT_ID_HEADER = "eventId";

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    /** SKIP LOCKED: si otra copia del servicio ya reservó una fila, esta pasada la salta en lugar de esperarla. */
    private static final String SELECT_PENDING = """
            SELECT id, event_id, aggregate_id, event_type, payload, traceparent
            FROM product_outbox
            WHERE published_at IS NULL
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """;
    private static final String MARK_PUBLISHED = "UPDATE product_outbox SET published_at = :now WHERE id = :id";
    private static final String DELETE_PUBLISHED = "DELETE FROM product_outbox WHERE published_at < :before";

    private final DatabaseClient database;
    private final KafkaTemplate<String, String> kafka;
    private final MessagingProperties properties;
    private final Clock clock;
    private final OutboxTracing tracing;
    private final TransactionalOperator transaction;
    /** Métricas para Grafana: eventos enviados a Kafka y pasadas que fallaron (Kafka caído). */
    private final Counter published;
    private final Counter failures;

    public OutboxRelay(DatabaseClient database, KafkaTemplate<String, String> kafka, MessagingProperties properties,
                       Clock clock, OutboxTracing tracing, MeterRegistry meters, TransactionalOperator transaction) {
        this.database = database;
        this.kafka = kafka;
        this.properties = properties;
        this.clock = clock;
        this.tracing = tracing;
        this.transaction = transaction;
        this.published = Counter.builder("tienda.outbox.published")
                .description("Eventos del outbox publicados en Kafka").register(meters);
        this.failures = Counter.builder("tienda.outbox.failures")
                .description("Pasadas del relay que fallaron porque Kafka no respondió").register(meters);
    }

    @Scheduled(fixedDelayString = "${app.messaging.relay.interval-ms:1000}")
    public void publishPending() {
        relayOnce().block(Duration.ofSeconds(30));
    }

    /** Una pasada: reserva un lote, lo publica y devuelve cuántos eventos quedaron publicados. */
    public Mono<Long> relayOnce() {
        Flux<PendingEvent> batch = database.sql(SELECT_PENDING)
                .bind("limit", properties.relay().batchSize())
                .map((row, metadata) -> new PendingEvent(
                        row.get("id", Long.class),
                        row.get("event_id", String.class),
                        row.get("aggregate_id", Long.class),
                        row.get("event_type", String.class),
                        row.get("payload", String.class),
                        row.get("traceparent", String.class)))
                .all()
                // Se lee el lote completo antes de enviar: dentro de la transacción todo usa una sola conexión, y en
                // ella no se puede ejecutar el UPDATE mientras la lectura sigue abierta (se bloquearían mutuamente)
                .collectList()
                .flatMapMany(Flux::fromIterable)
                // concatMap: uno tras otro, en el orden del lote; si uno falla, los siguientes esperan
                .concatMap(event -> send(event).then(markPublished(event.id()))
                        .doOnSuccess(done -> published.increment())
                        .thenReturn(event))
                // Si Kafka falla, se confirma lo ya publicado y el resto queda pendiente para la próxima pasada
                .onErrorResume(error -> {
                    failures.increment();
                    log.warn("[OUTBOX] Kafka no disponible, se reintentará: {}", error.getMessage());
                    return Flux.empty();
                });
        return transaction.transactional(batch)
                .count()
                .doOnNext(sent -> {
                    if (sent > 0) {
                        log.info("[OUTBOX] {} evento(s) publicados en {}", sent, properties.productsTopic());
                    }
                })
                .onErrorResume(error -> {
                    failures.increment();
                    log.warn("[OUTBOX] No se pudo leer el outbox, se reintentará: {}", error.getMessage());
                    return Mono.just(0L);
                });
    }

    @Scheduled(fixedDelayString = "${app.messaging.relay.cleanup-interval-ms:3600000}")
    public void cleanUpPublished() {
        deletePublished().block(Duration.ofSeconds(30));
    }

    /** Borra los eventos publicados hace más tiempo que la retención configurada (por defecto, 7 días). */
    public Mono<Long> deletePublished() {
        return database.sql(DELETE_PUBLISHED)
                .bind("before", LocalDateTime.now(clock).minus(properties.relay().retention()))
                .fetch()
                .rowsUpdated()
                .doOnNext(deleted -> {
                    if (deleted > 0) {
                        log.info("[OUTBOX] {} evento(s) publicados borrados por antigüedad", deleted);
                    }
                })
                .onErrorResume(error -> {
                    log.warn("[OUTBOX] No se pudo limpiar el outbox, se reintentará: {}", error.getMessage());
                    return Mono.just(0L);
                });
    }

    private Mono<Void> send(PendingEvent event) {
        ProducerRecord<String, String> message = new ProducerRecord<>(
                properties.productsTopic(), String.valueOf(event.aggregateId()), event.payload());
        message.headers().add(EVENT_TYPE_HEADER, event.eventType().getBytes(StandardCharsets.UTF_8));
        message.headers().add(EVENT_ID_HEADER, event.eventId().getBytes(StandardCharsets.UTF_8));
        // La traza de la petición original continúa en el mensaje (ver OutboxTracing).
        // El envío va en otro grupo de hilos: si Kafka tarda en responder, no traba los hilos de la base de datos.
        return tracing.publish(event.traceparent(), message,
                        () -> Mono.fromFuture(() -> kafka.send(message)).subscribeOn(Schedulers.boundedElastic()))
                .then();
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
