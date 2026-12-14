package com.microservice.product.application.port.in;

import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface GetProductUseCase {

    Mono<Product> execute(Long id);
}
