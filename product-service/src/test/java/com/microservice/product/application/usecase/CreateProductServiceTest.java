package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.InvalidProductException;
import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;

import static com.microservice.product.ProductFixtures.STOCK;
import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.BRAND;
import static com.microservice.product.ProductFixtures.NOW;
import static com.microservice.product.ProductFixtures.PRICE;
import static com.microservice.product.ProductFixtures.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CreateProductService · crear producto")
class CreateProductServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @Mock
    private ProductEventPublisher events;

    private CreateProductService service;

    @BeforeEach
    void setUp() {
        lenient().when(events.publish(any())).thenReturn(Mono.empty());
        service = new CreateProductService(repository, events, FIXED_CLOCK);
    }

    private void saveReturnsWithId(long id) {
        when(repository.save(any(Product.class)))
                .thenAnswer(inv -> {
                    Product p = inv.getArgument(0);
                    return Mono.just(new Product(id, p.code(), p.name(), p.brand(), p.category(),
                            p.description(), p.price(), p.stock(),
                            p.createdAt(), p.updatedAt(), 0L));
                });
    }

    @Test
    @DisplayName("crea el producto cuando el código está libre")
    void createsProductWhenCodeIsFree() {
        when(repository.existsByCode("ELE-01")).thenReturn(Mono.just(false));
        saveReturnsWithId(1L);

        StepVerifier.create(service.execute(command("ele-01")))
                .assertNext(saved -> {
                    assertThat(saved.id()).isEqualTo(1L);
                    assertThat(saved.code()).isEqualTo("ELE-01");
                    assertThat(saved.category()).isEqualTo(Category.ELECTRONICA);
                    assertThat(saved.createdAt()).isEqualTo(NOW);
                })
                .verifyComplete();

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().id()).isNull();
        assertThat(captor.getValue().version()).as("la versión la asigna la persistencia").isNull();
    }

    @Test
    @DisplayName("guarda todos los campos del comando y fija createdAt = updatedAt = ahora")
    void savesEveryFieldOfTheCommand() {
        when(repository.existsByCode("ELE-01")).thenReturn(Mono.just(false));
        saveReturnsWithId(1L);

        StepVerifier.create(service.execute(command("ELE-01"))).expectNextCount(1).verifyComplete();

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(repository).save(captor.capture());
        Product saved = captor.getValue();
        assertThat(saved.name()).isEqualTo("Audífonos inalámbricos");
        assertThat(saved.brand()).isEqualTo(BRAND);
        assertThat(saved.description()).isEqualTo("Bluetooth 5.3, 30 horas de batería");
        assertThat(saved.price()).isEqualByComparingTo(PRICE);
        assertThat(saved.stock()).isEqualByComparingTo(STOCK);
        assertThat(saved.createdAt()).isEqualTo(NOW);
        assertThat(saved.updatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("normaliza el código (trim + mayúsculas) antes de comprobar si existe")
    void normalizesCodeBeforeCheckingUniqueness() {
        when(repository.existsByCode("ROP-01")).thenReturn(Mono.just(false));
        saveReturnsWithId(1L);

        StepVerifier.create(service.execute(command("  rop-01 ")))
                .assertNext(saved -> assertThat(saved.code()).isEqualTo("ROP-01"))
                .verifyComplete();

        verify(repository).existsByCode("ROP-01");
    }

    @Test
    @DisplayName("falla con conflicto cuando el código ya existe y no guarda")
    void failsWithConflictWhenCodeExists() {
        when(repository.existsByCode("ELE-01")).thenReturn(Mono.just(true));

        StepVerifier.create(service.execute(command("ELE-01")))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(DuplicateProductCodeException.class)
                        .hasMessageContaining("ELE-01"))
                .verify();

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("regla de negocio: el stock no puede ser negativo (no toca el repositorio)")
    void failsWithoutTouchingRepositoryWhenStockIsNegative() {
        ProductCommand invalid = new ProductCommand("ELE-01", "Audífonos", "Sonora", Category.ELECTRONICA,
                null, new BigDecimal("50.00"), -1);

        StepVerifier.create(service.execute(invalid))
                .expectError(InvalidProductException.class)
                .verify();

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("regla de negocio: campos obligatorios (no toca el repositorio)")
    void failsWithoutTouchingRepositoryWhenRequiredDataIsMissing() {
        ProductCommand invalid = new ProductCommand("ELE-01", " ", BRAND, null, null, PRICE, STOCK);

        StepVerifier.create(service.execute(invalid))
                .expectError(InvalidProductException.class)
                .verify();

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("propaga el error si la base rechaza el insert (p. ej. carrera con el mismo código)")
    void propagatesErrorWhenSaveFails() {
        when(repository.existsByCode("ELE-01")).thenReturn(Mono.just(false));
        when(repository.save(any())).thenReturn(Mono.error(new DuplicateKeyException("uk_products_code")));

        StepVerifier.create(service.execute(command("ELE-01")))
                .expectError(DuplicateKeyException.class)
                .verify();
    }

    @Test
    @DisplayName("propaga el error si falla la comprobación de unicidad y no guarda")
    void propagatesErrorWhenUniquenessCheckFails() {
        when(repository.existsByCode("ELE-01")).thenReturn(Mono.error(new IllegalStateException("db down")));

        StepVerifier.create(service.execute(command("ELE-01")))
                .expectErrorMessage("db down")
                .verify();

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("es perezoso: no accede al repositorio hasta que alguien se suscribe")
    void isLazyUntilSubscription() {
        Mono<Product> pipeline = service.execute(command("ELE-01"));

        verifyNoInteractions(repository);
        assertThat(pipeline).isNotNull();
    }
}
