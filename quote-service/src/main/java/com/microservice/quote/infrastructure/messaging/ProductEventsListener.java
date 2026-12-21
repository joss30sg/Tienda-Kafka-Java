package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.application.dto.ProductChange;
import com.microservice.quote.application.port.in.ApplyProductChangeUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Consume los eventos de product-service y actualiza el catálogo local.
 *
 * <p>La clave del mensaje es el id del producto: todos los eventos de un producto llegan a la misma partición y en
 * orden. El offset se confirma solo después de aplicar el cambio; si el servicio cae antes, el evento se vuelve a
 * leer y el caso de uso lo descarta por versión (idempotencia).</p>
 */
@Component
public class ProductEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ProductEventsListener.class);

    static final String CHANGES_METRIC = "tienda.catalog.changes";

    private final ApplyProductChangeUseCase applyChange;
    private final ObjectMapper mapper;
    private final MeterRegistry meters;

    public ProductEventsListener(ApplyProductChangeUseCase applyChange, ObjectMapper mapper, MeterRegistry meters) {
        this.applyChange = applyChange;
        this.mapper = mapper;
        this.meters = meters;
    }

    @KafkaListener(topics = "${app.messaging.products-topic}", groupId = "${spring.kafka.consumer.group-id}")
    public void onProductEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        ProductChange change = validate(mapper.readValue(record.value(), ProductChange.class));
        boolean applied = Boolean.TRUE.equals(applyChange.execute(change).block(Duration.ofSeconds(10)));
        // Métrica para Grafana: cuántos cambios se aplican y cuántos se descartan por repetidos o atrasados
        meters.counter(CHANGES_METRIC, "type", change.type().name(), "result", applied ? "applied" : "discarded")
                .increment();
        log.info("[CATALOGO] {} producto={} versión={} -> {}", change.type(), change.code(), change.version(),
                applied ? "aplicado" : "descartado (repetido o atrasado)");
    }

    private static ProductChange validate(ProductChange change) {
        if (change.type() == null || change.productId() == null || change.code() == null) {
            throw new InvalidProductEventException("Evento de producto sin tipo, id o código");
        }
        boolean needsData = change.type() != ProductChange.ChangeType.DELETED;
        if (needsData && (change.category() == null || change.price() == null
                || change.stock() == null || change.name() == null || change.brand() == null)) {
            throw new InvalidProductEventException("Evento " + change.type() + " incompleto para el producto " + change.code());
        }
        return change;
    }
}
