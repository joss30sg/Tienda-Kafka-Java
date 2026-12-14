package com.microservice.product.application.usecase;

import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.product;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ListAllProductsService · catálogo completo como Flux")
class ListAllProductsServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @InjectMocks
    private ListAllProductsService service;

    @Test
    @DisplayName("emite cada producto en el orden en que la base los entrega")
    void emitsEveryProductInDatabaseOrder() {
        when(repository.findAllOrdered()).thenReturn(Flux.just(
                product(2L, "A-2", "Arroz"), product(1L, "V-1", "Audífonos")));

        StepVerifier.create(service.execute().map(Product::code))
                .expectNext("A-2", "V-1")
                .verifyComplete();
    }

    @Test
    @DisplayName("sin productos completa el flujo sin emitir elementos")
    void completesEmptyWhenThereAreNoProducts() {
        when(repository.findAllOrdered()).thenReturn(Flux.empty());

        StepVerifier.create(service.execute()).verifyComplete();
    }

    @Test
    @DisplayName("propaga el error de la base sin ocultarlo")
    void propagatesRepositoryErrors() {
        when(repository.findAllOrdered()).thenReturn(Flux.error(new IllegalStateException("db down")));

        StepVerifier.create(service.execute())
                .expectErrorMessage("db down")
                .verify();
    }
}
