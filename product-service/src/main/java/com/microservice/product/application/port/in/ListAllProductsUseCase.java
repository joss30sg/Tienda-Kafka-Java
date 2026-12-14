package com.microservice.product.application.port.in;

import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Flux;

@FunctionalInterface
public interface ListAllProductsUseCase {

    Flux<Product> execute();
}
