package com.microservice.product.application.usecase;

import com.microservice.product.application.port.in.ListAllProductsUseCase;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Flux;

/**
 * Catálogo completo como flujo reactivo: cada producto se emite en cuanto la base lo entrega,
 * sin reunir la lista en memoria. El orden (nombre y luego id) se resuelve en la base.
 */
public class ListAllProductsService implements ListAllProductsUseCase {

    private final ProductRepositoryPort repository;

    public ListAllProductsService(ProductRepositoryPort repository) {
        this.repository = repository;
    }

    @Override
    public Flux<Product> execute() {
        return repository.findAllOrdered();
    }
}
