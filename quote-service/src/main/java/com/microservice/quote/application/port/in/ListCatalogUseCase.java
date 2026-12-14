package com.microservice.quote.application.port.in;

import com.microservice.quote.domain.model.CatalogProduct;
import reactor.core.publisher.Flux;

public interface ListCatalogUseCase {

    Flux<CatalogProduct> execute();
}
