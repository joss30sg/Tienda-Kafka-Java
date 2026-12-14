package com.microservice.quote.application.usecase;

import com.microservice.quote.application.port.in.ListCatalogUseCase;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import reactor.core.publisher.Flux;

public class ListCatalogService implements ListCatalogUseCase {

    private final CatalogRepositoryPort catalog;

    public ListCatalogService(CatalogRepositoryPort catalog) {
        this.catalog = catalog;
    }

    @Override
    public Flux<CatalogProduct> execute() {
        return catalog.findAllActive();
    }
}
