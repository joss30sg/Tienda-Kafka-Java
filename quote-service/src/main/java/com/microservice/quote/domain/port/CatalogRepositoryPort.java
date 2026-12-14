package com.microservice.quote.domain.port;

import com.microservice.quote.domain.model.CatalogProduct;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Catálogo local de productos (proyección de los eventos de product-service). */
public interface CatalogRepositoryPort {

    Mono<CatalogProduct> findById(Long productId);

    Mono<CatalogProduct> findActiveByCode(String code);

    Flux<CatalogProduct> findAllActive();

    Mono<Void> save(CatalogProduct product);
}
