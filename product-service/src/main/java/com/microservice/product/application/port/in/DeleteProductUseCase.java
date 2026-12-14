package com.microservice.product.application.port.in;

import reactor.core.publisher.Mono;

@FunctionalInterface
public interface DeleteProductUseCase {

    Mono<Void> execute(Long id);
}
