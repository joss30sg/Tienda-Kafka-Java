package com.microservice.product.application.port.in;

import com.microservice.product.application.dto.Page;
import com.microservice.product.application.dto.PageQuery;
import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface ListProductsUseCase {

    Mono<Page<Product>> execute(PageQuery query);
}
