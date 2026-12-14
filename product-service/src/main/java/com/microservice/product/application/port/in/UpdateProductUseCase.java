package com.microservice.product.application.port.in;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface UpdateProductUseCase {

    /**
     * @param expectedVersion versión que el cliente leyó; si ya no es la actual, falla (concurrencia optimista)
     */
    Mono<Product> execute(Long id, long expectedVersion, ProductCommand command);
}
