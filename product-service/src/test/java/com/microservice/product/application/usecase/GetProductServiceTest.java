package com.microservice.product.application.usecase;

import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetProductService · consultar un producto")
class GetProductServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @InjectMocks
    private GetProductService service;

    @Test
    @DisplayName("devuelve el producto existente con su versión")
    void returnsExistingProduct() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos", 4L)));

        StepVerifier.create(service.execute(1L))
                .assertNext(found -> {
                    assertThat(found.code()).isEqualTo("ELE-01");
                    assertThat(found.version()).isEqualTo(4L);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("falla con 404 cuando el producto no existe")
    void failsWhenProductDoesNotExist() {
        when(repository.findById(8L)).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(8L))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(ProductNotFoundException.class)
                        .hasMessageContaining("8"))
                .verify();
    }

    @Test
    @DisplayName("propaga los errores del repositorio")
    void propagatesRepositoryErrors() {
        when(repository.findById(1L)).thenReturn(Mono.error(new IllegalStateException("db down")));

        StepVerifier.create(service.execute(1L))
                .expectErrorMessage("db down")
                .verify();
    }
}
