package com.microservice.product.application.usecase;

import com.microservice.product.application.port.in.GetProductUseCase;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Mono;

public class GetProductService implements GetProductUseCase {

    private final ProductRepositoryPort repository;

    public GetProductService(ProductRepositoryPort repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Product> execute(Long id) {
        return repository.findById(id)
                .switchIfEmpty(Mono.error(() -> new ProductNotFoundException(id)));
    }
}
