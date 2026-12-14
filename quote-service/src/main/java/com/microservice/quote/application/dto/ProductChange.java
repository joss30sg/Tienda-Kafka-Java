package com.microservice.quote.application.dto;

import com.microservice.quote.domain.model.Category;

import java.math.BigDecimal;

/**
 * Cambio de producto recibido de product-service (evento CREATED, UPDATED o DELETED).
 *
 * @param version versión del producto en el origen: sirve para descartar repetidos y atrasados
 */
public record ProductChange(
        String eventId,
        ChangeType type,
        Long productId,
        String code,
        String name,
        String brand,
        Category category,
        BigDecimal price,
        Integer stock,
        long version) {

    public enum ChangeType {
        CREATED,
        UPDATED,
        DELETED
    }
}
