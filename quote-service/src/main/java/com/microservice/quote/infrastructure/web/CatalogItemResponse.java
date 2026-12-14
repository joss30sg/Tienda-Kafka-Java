package com.microservice.quote.infrastructure.web;

import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;

import java.math.BigDecimal;

public record CatalogItemResponse(
        String code,
        String name,
        String brand,
        Category category,
        BigDecimal price,
        int stock,
        long version) {

    static CatalogItemResponse from(CatalogProduct product) {
        return new CatalogItemResponse(product.code(), product.name(), product.brand(), product.category(),
                product.price(), product.stock(), product.version());
    }
}
