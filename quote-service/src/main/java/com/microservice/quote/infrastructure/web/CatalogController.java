package com.microservice.quote.infrastructure.web;

import com.microservice.quote.application.port.in.ListCatalogUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@Tag(name = "Catálogo")
@SecurityRequirement(name = "bearer")
public class CatalogController {

    public static final String BASE_PATH = "/api/v1/catalog";

    private final ListCatalogUseCase listCatalog;

    public CatalogController(ListCatalogUseCase listCatalog) {
        this.listCatalog = listCatalog;
    }

    @GetMapping(BASE_PATH)
    @Operation(summary = "Productos que se pueden cotizar (copia local sincronizada por Kafka)")
    public Flux<CatalogItemResponse> list() {
        return listCatalog.execute().map(CatalogItemResponse::from);
    }
}
