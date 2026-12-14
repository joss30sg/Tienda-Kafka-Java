package com.microservice.product.application.dto;

import com.microservice.product.domain.model.Category;

import java.math.BigDecimal;

/**
 * Datos de entrada de los casos de uso de creación y actualización.
 */
public record ProductCommand(
        String code,
        String name,
        String brand,
        Category category,
        String description,
        BigDecimal price,
        Integer stock) {
}
