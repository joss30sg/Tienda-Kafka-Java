package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.Page;
import com.microservice.product.application.dto.PageQuery;
import com.microservice.product.application.port.in.ListProductsUseCase;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Mono;

/**
 * Lista paginada. El orden y el corte de la página se resuelven en la base de datos
 * (ORDER BY + LIMIT/OFFSET): nunca se carga la tabla completa en memoria.
 */
public class ListProductsService implements ListProductsUseCase {

    private final ProductRepositoryPort repository;

    public ListProductsService(ProductRepositoryPort repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Page<Product>> execute(PageQuery query) {
        return Mono.zip(
                repository.findPage(query.offset(), query.size()).collectList(),
                repository.count(),
                (content, total) -> new Page<>(content, query.page(), query.size(), total));
    }
}
