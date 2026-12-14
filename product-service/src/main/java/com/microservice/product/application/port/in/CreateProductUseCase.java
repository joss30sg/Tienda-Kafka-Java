package com.microservice.product.application.port.in;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface CreateProductUseCase {

    Mono<Product> execute(ProductCommand command);
}
