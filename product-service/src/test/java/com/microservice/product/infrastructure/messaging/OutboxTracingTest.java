package com.microservice.product.infrastructure.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelPropagator;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.micrometer.tracing.propagation.Propagator;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La traza no se corta en el outbox: se usa un OpenTelemetry real con un exportador en memoria para ver
 * los spans que se generan, igual que los vería Jaeger.
 */
@DisplayName("OutboxTracing · la traza continúa a través del outbox")
class OutboxTracingTest {

    private static final String TOPIC = "store.products.v1";

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private SdkTracerProvider provider;
    private Tracer tracer;
    private OutboxTracing tracing;

    @BeforeEach
    void setUp() {
        provider = SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
        io.opentelemetry.api.trace.Tracer otel = provider.get("test");
        tracer = new OtelTracer(otel, new OtelCurrentTraceContext(), event -> { });
        Propagator propagator = new OtelPropagator(
                ContextPropagators.create(W3CTraceContextPropagator.getInstance()), otel);
        tracing = new OutboxTracing(tracer, propagator);
    }

    @AfterEach
    void close() {
        provider.close();
    }

    /** Simula la petición HTTP que creó el evento y devuelve el traceparent que se guardaría en el outbox. */
    private String traceparentOf(Span request) {
        try (Tracer.SpanInScope scope = tracer.withSpan(request)) {
            return tracing.traceparent().block().orElseThrow();
        }
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private SpanData exported(String name) {
        return exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void withoutAnActiveTraceThereIsNothingToSave() {
        StepVerifier.create(tracing.traceparent()).expectNext(Optional.empty()).verifyComplete();
    }

    @Test
    void savesTheTraceparentOfTheCurrentRequest() {
        Span request = tracer.nextSpan().name("POST /api/v1/products").start();

        String traceparent = traceparentOf(request);
        request.end();

        // Formato W3C: 00-<traceId>-<spanId>-<flags>
        assertThat(traceparent).startsWith("00-" + request.context().traceId() + "-" + request.context().spanId() + "-");
    }

    @Test
    void publishesInsideASpanThatIsChildOfTheOriginalRequest() {
        Span request = tracer.nextSpan().name("POST /api/v1/products").start();
        String traceparent = traceparentOf(request);
        request.end();
        ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, "1", "{}");

        StepVerifier.create(tracing.publish(traceparent, record, () -> Mono.just("enviado")))
                .expectNext("enviado")
                .verifyComplete();

        SpanData publish = exported("outbox publish " + TOPIC);
        assertThat(publish.getTraceId()).isEqualTo(request.context().traceId());
        assertThat(publish.getParentSpanId()).isEqualTo(request.context().spanId());
        assertThat(publish.getKind()).isEqualTo(SpanKind.PRODUCER);
        assertThat(publish.getAttributes().get(AttributeKey.stringKey("messaging.destination.name"))).isEqualTo(TOPIC);
        // El consumidor recibe el span de publicación como padre: así continúa la misma traza
        assertThat(header(record, "traceparent"))
                .isEqualTo("00-" + publish.getTraceId() + "-" + publish.getSpanId() + "-01");
    }

    @Test
    void aFailedSendIsMarkedAsAnErrorInTheTrace() {
        Span request = tracer.nextSpan().name("POST /api/v1/products").start();
        String traceparent = traceparentOf(request);
        request.end();

        StepVerifier.create(tracing.publish(traceparent, new ProducerRecord<>(TOPIC, "1", "{}"),
                        () -> Mono.error(new IllegalStateException("broker caído"))))
                .expectError(IllegalStateException.class)
                .verify();

        assertThat(exported("outbox publish " + TOPIC).getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
    }

    @Test
    void eventsWithoutASavedTraceAreSentWithoutASpan() {
        ProducerRecord<String, String> record = new ProducerRecord<>(TOPIC, "1", "{}");

        StepVerifier.create(tracing.publish(null, record, () -> Mono.just("enviado")))
                .expectNext("enviado").verifyComplete();
        StepVerifier.create(tracing.publish(" ", record, () -> Mono.just("enviado")))
                .expectNext("enviado").verifyComplete();

        assertThat(record.headers().lastHeader("traceparent")).isNull();
        assertThat(exporter.getFinishedSpanItems()).isEmpty();
    }

    @Test
    void withoutTracingConfiguredItDoesNothing() {
        StaticListableBeanFactory noBeans = new StaticListableBeanFactory();
        OutboxTracing disabled = new OutboxTracing(noBeans.getBeanProvider(Tracer.class),
                noBeans.getBeanProvider(Propagator.class));

        StepVerifier.create(disabled.traceparent()).expectNext(Optional.empty()).verifyComplete();
    }
}
