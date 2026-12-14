package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.PageQuery;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ListProductsService · listar productos paginados")
class ListProductsServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @InjectMocks
    private ListProductsService service;

    @Test
    @DisplayName("devuelve la página pedida con los datos de paginación")
    void returnsRequestedPageWithMetadata() {
        when(repository.findPage(0, 2)).thenReturn(Flux.just(
                product(1L, "A-1", "Arroz"), product(2L, "H-1", "Hogar")));
        when(repository.count()).thenReturn(Mono.just(5L));

        StepVerifier.create(service.execute(new PageQuery(0, 2)))
                .assertNext(page -> {
                    assertThat(page.content()).extracting(Product::name).containsExactly("Arroz", "Hogar");
                    assertThat(page.page()).isZero();
                    assertThat(page.size()).isEqualTo(2);
                    assertThat(page.totalElements()).isEqualTo(5);
                    assertThat(page.totalPages()).isEqualTo(3);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("calcula el desplazamiento en la base a partir de página y tamaño (no carga todo en memoria)")
    void delegatesOffsetAndLimitToTheDatabase() {
        when(repository.findPage(40, 20)).thenReturn(Flux.empty());
        when(repository.count()).thenReturn(Mono.just(45L));

        StepVerifier.create(service.execute(new PageQuery(2, 20)))
                .assertNext(page -> assertThat(page.totalPages()).isEqualTo(3))
                .verifyComplete();

        verify(repository).findPage(40, 20);
    }

    @Test
    @DisplayName("conserva el orden en que la base entrega los productos")
    void keepsDatabaseOrder() {
        when(repository.findPage(0, 20)).thenReturn(Flux.just(
                product(3L, "S-3", "Polo"), product(1L, "V-1", "Audífonos")));
        when(repository.count()).thenReturn(Mono.just(2L));

        StepVerifier.create(service.execute(new PageQuery(0, 20)))
                .assertNext(page -> assertThat(page.content()).extracting(Product::id).containsExactly(3L, 1L))
                .verifyComplete();
    }

    @Test
    @DisplayName("sin productos devuelve una página vacía con 0 páginas")
    void returnsEmptyPageWhenThereAreNoProducts() {
        when(repository.findPage(0, 20)).thenReturn(Flux.empty());
        when(repository.count()).thenReturn(Mono.just(0L));

        StepVerifier.create(service.execute(new PageQuery(0, 20)))
                .assertNext(page -> {
                    assertThat(page.content()).isEmpty();
                    assertThat(page.totalElements()).isZero();
                    assertThat(page.totalPages()).isZero();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("una página más allá del final viene vacía pero con el total real")
    void pageBeyondTheEndIsEmpty() {
        when(repository.findPage(100, 10)).thenReturn(Flux.empty());
        when(repository.count()).thenReturn(Mono.just(3L));

        StepVerifier.create(service.execute(new PageQuery(10, 10)))
                .assertNext(page -> {
                    assertThat(page.content()).isEmpty();
                    assertThat(page.totalElements()).isEqualTo(3);
                    assertThat(page.totalPages()).isEqualTo(1);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("propaga los errores del repositorio")
    void propagatesRepositoryErrors() {
        when(repository.findPage(0, 20)).thenReturn(Flux.error(new IllegalStateException("db down")));
        when(repository.count()).thenReturn(Mono.just(1L));

        StepVerifier.create(service.execute(new PageQuery(0, 20)))
                .expectErrorMessage("db down")
                .verify();
    }
}
