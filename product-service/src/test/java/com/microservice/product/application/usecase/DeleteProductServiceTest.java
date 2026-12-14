package com.microservice.product.application.usecase;

import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DeleteProductService · eliminar producto")
class DeleteProductServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @Mock
    private ProductEventPublisher events;

    private DeleteProductService service;

    @BeforeEach
    void setUp() {
        lenient().when(events.publish(any())).thenReturn(Mono.empty());
        service = new DeleteProductService(repository, events, FIXED_CLOCK);
    }

    @Test
    @DisplayName("elimina el producto existente usando su id")
    void deletesExistingProduct() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.deleteById(1L)).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(1L)).verifyComplete();

        verify(repository).deleteById(1L);
    }

    @Test
    @DisplayName("falla con 404 cuando el producto no existe y no elimina nada")
    void failsWhenProductDoesNotExist() {
        when(repository.findById(7L)).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(7L))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(ProductNotFoundException.class)
                        .hasMessageContaining("7"))
                .verify();

        verify(repository, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("propaga el error si la base falla al eliminar")
    void propagatesErrorWhenDeleteFails() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.deleteById(1L)).thenReturn(Mono.error(new IllegalStateException("db down")));

        StepVerifier.create(service.execute(1L))
                .expectErrorMessage("db down")
                .verify();
    }

    @Test
    @DisplayName("propaga el error si falla la búsqueda y no intenta eliminar")
    void propagatesErrorWhenLookupFails() {
        when(repository.findById(1L)).thenReturn(Mono.error(new IllegalStateException("timeout")));

        StepVerifier.create(service.execute(1L))
                .expectErrorMessage("timeout")
                .verify();

        verify(repository, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("es perezoso: no elimina hasta que alguien se suscribe")
    void isLazyUntilSubscription() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));

        Mono<Void> pipeline = service.execute(1L);

        verify(repository, never()).deleteById(anyLong());
        assertThat(pipeline).isNotNull();
    }
}
