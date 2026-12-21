package com.microservice.product.infrastructure.messaging;

import io.micrometer.context.ContextSnapshot;
import io.micrometer.context.ContextSnapshotFactory;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Mantiene la traza completa aunque el evento pase por el outbox.
 *
 * <p><b>El problema:</b> el evento no se envía a Kafka durante la petición HTTP, sino segundos después, desde el
 * relay y en otro hilo. Sin hacer nada, la traza se cortaría ahí y en Jaeger se verían dos viajes sin relación.</p>
 *
 * <p><b>La solución:</b> al guardar el evento se guarda también el identificador de la traza ({@code traceparent},
 * estándar W3C). Cuando el relay lo publica, abre un span "outbox publish" como hijo de la petición original y
 * envía su {@code traceparent} en las cabeceras del mensaje, así el consumidor continúa la misma traza.</p>
 *
 * <p>Si la aplicación arranca sin tracing (por ejemplo, en las pruebas), todo esto no hace nada.</p>
 */
@Component
public class OutboxTracing {

    static final String TRACEPARENT = "traceparent";
    private static final ContextSnapshotFactory SNAPSHOTS = ContextSnapshotFactory.builder().build();

    private final Tracer tracer;
    private final Propagator propagator;

    @Autowired
    public OutboxTracing(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        this(tracer.getIfAvailable(() -> Tracer.NOOP), propagator.getIfAvailable(() -> Propagator.NOOP));
    }

    OutboxTracing(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /**
     * {@code traceparent} de la petición en curso, leído del contexto de Reactor (en WebFlux la traza viaja en
     * el contexto del flujo reactivo, no en el hilo).
     */
    public Mono<Optional<String>> traceparent() {
        return Mono.deferContextual(context -> {
            try (ContextSnapshot.Scope scope = SNAPSHOTS.setThreadLocalsFrom(context)) {
                return Mono.just(currentTraceparent());
            }
        });
    }

    /** {@code traceparent} de la traza activa en este hilo. */
    Optional<String> currentTraceparent() {
        TraceContext context = tracer.currentTraceContext().context();
        if (context == null) {
            return Optional.empty();
        }
        Map<String, String> carrier = new HashMap<>();
        propagator.inject(context, carrier, Map::put);
        return Optional.ofNullable(carrier.get(TRACEPARENT));
    }

    /**
     * Envía el mensaje dentro de un span "outbox publish", hijo de la petición que creó el evento.
     * Sin {@code traceparent} guardado (eventos anteriores a esta función), envía sin span.
     */
    public <T> Mono<T> publish(String traceparent, ProducerRecord<String, String> record, Supplier<Mono<T>> send) {
        if (traceparent == null || traceparent.isBlank()) {
            return send.get();
        }
        Span span = propagator.extract(Map.of(TRACEPARENT, traceparent), Map::get)
                .name("outbox publish " + record.topic())
                .kind(Span.Kind.PRODUCER)
                .tag("messaging.destination.name", record.topic())
                .start();
        Map<String, String> headers = new HashMap<>();
        propagator.inject(span.context(), headers, Map::put);
        headers.forEach((name, value) -> record.headers().add(name, value.getBytes(StandardCharsets.UTF_8)));
        return Mono.defer(send)
                .doOnError(span::error)
                .doFinally(signal -> span.end());
    }
}
