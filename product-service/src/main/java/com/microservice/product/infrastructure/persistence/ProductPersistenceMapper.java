package com.microservice.product.infrastructure.persistence;

import com.microservice.product.domain.model.Product;

final class ProductPersistenceMapper {

    private ProductPersistenceMapper() {
    }

    static ProductEntity toEntity(Product product) {
        return new ProductEntity(
                product.id(), product.code(), product.name(), product.brand(), product.category(),
                product.description(), product.price(), product.stock(),
                product.createdAt(), product.updatedAt(), product.version());
    }

    static Product toDomain(ProductEntity entity) {
        return new Product(
                entity.id(), entity.code(), entity.name(), entity.brand(), entity.category(),
                entity.description(), entity.price(), entity.stock(),
                entity.createdAt(), entity.updatedAt(), entity.version());
    }
}
