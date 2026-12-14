package com.microservice.product.domain.event;

import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Hecho de negocio sobre un producto que otros servicios necesitan conocer
 * (por ejemplo, el servicio de cotizaciones mantiene su catálogo con estos eventos).
 *
 * <p>Lleva una copia completa del producto y su versión: el consumidor puede descartar
 * eventos repetidos o atrasados comparando versiones (entrega "al menos una vez").</p>
 */
public record ProductEvent(
        String eventId,
        ProductEventType type,
        Long productId,
        String code,
        String name,
        String brand,
        Category category,
        BigDecimal price,
        Integer stock,
        long version,
        LocalDateTime occurredAt) {

    public static ProductEvent created(Product product, LocalDateTime now) {
        return of(ProductEventType.CREATED, product, product.version(), now);
    }

    public static ProductEvent updated(Product product, LocalDateTime now) {
        return of(ProductEventType.UPDATED, product, product.version(), now);
    }

    /** La eliminación cuenta como una versión más, para que ningún evento anterior la revierta. */
    public static ProductEvent deleted(Product product, LocalDateTime now) {
        return of(ProductEventType.DELETED, product, product.version() + 1, now);
    }

    private static ProductEvent of(ProductEventType type, Product product, Long version, LocalDateTime now) {
        return new ProductEvent(UUID.randomUUID().toString(), type, product.id(), product.code(), product.name(),
                product.brand(), product.category(), product.price(), product.stock(),
                version == null ? 0L : version, now);
    }
}
