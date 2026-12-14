package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.InvalidProductException;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.exception.ProductVersionConflictException;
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
import org.springframework.dao.OptimisticLockingFailureException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;

import static com.microservice.product.ProductFixtures.CREATED;
import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.BRAND;
import static com.microservice.product.ProductFixtures.NOW;
import static com.microservice.product.ProductFixtures.command;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UpdateProductService · actualizar producto")
class UpdateProductServiceTest {

    @Mock
    private ProductRepositoryPort repository;

    @Mock
    private ProductEventPublisher events;

    private UpdateProductService service;

    @BeforeEach
    void setUp() {
        lenient().when(events.publish(any())).thenReturn(Mono.empty());
        service = new UpdateProductService(repository, events, FIXED_CLOCK);
    }

    private void saveEchoesArgument() {
        when(repository.save(any(Product.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    @Test
    @DisplayName("actualiza manteniendo el mismo código, conserva createdAt y renueva updatedAt")
    void updatesExistingProduct() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Viejo")));
        when(repository.findByCode("ELE-01")).thenReturn(Mono.just(product(1L, "ELE-01", "Viejo")));
        saveEchoesArgument();

        StepVerifier.create(service.execute(1L, 0L, command("ELE-01")))
                .assertNext(updated -> {
                    assertThat(updated.id()).isEqualTo(1L);
                    assertThat(updated.name()).isEqualTo("Audífonos inalámbricos");
                    assertThat(updated.createdAt()).isEqualTo(CREATED);
                    assertThat(updated.updatedAt()).isEqualTo(NOW);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("permite cambiar a un código nuevo que nadie usa")
    void allowsChangingToAFreeCode() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.findByCode("ELE-02")).thenReturn(Mono.empty());
        saveEchoesArgument();

        StepVerifier.create(service.execute(1L, 0L, command("ELE-02")))
                .assertNext(updated -> assertThat(updated.code()).isEqualTo("ELE-02"))
                .verifyComplete();
    }

    @Test
    @DisplayName("normaliza el código antes de comprobar si pertenece a otro producto")
    void normalizesCodeBeforeCheckingOwnership() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.findByCode("ROP-02")).thenReturn(Mono.empty());
        saveEchoesArgument();

        StepVerifier.create(service.execute(1L, 0L, command(" rop-02 "))).expectNextCount(1).verifyComplete();

        verify(repository).findByCode("ROP-02");
    }

    @Test
    @DisplayName("guarda todos los campos nuevos con el mismo id")
    void savesEveryNewFieldWithTheSameId() {
        when(repository.findById(5L)).thenReturn(Mono.just(product(5L, "ELE-01", "Audífonos")));
        when(repository.findByCode("HOG-01")).thenReturn(Mono.empty());
        saveEchoesArgument();
        ProductCommand change = new ProductCommand("HOG-01", "Juego de sábanas", "Casa Linda",
                Category.HOGAR, "Algodón 200 hilos", new BigDecimal("30.00"), 250000);

        StepVerifier.create(service.execute(5L, 0L, change)).expectNextCount(1).verifyComplete();

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(repository).save(captor.capture());
        Product saved = captor.getValue();
        assertThat(saved.id()).isEqualTo(5L);
        assertThat(saved.name()).isEqualTo("Juego de sábanas");
        assertThat(saved.brand()).isEqualTo("Casa Linda");
        assertThat(saved.category()).isEqualTo(Category.HOGAR);
        assertThat(saved.description()).isEqualTo("Algodón 200 hilos");
        assertThat(saved.price()).isEqualByComparingTo("30.00");
        assertThat(saved.stock()).isEqualTo(250000);
    }

    @Test
    @DisplayName("falla con 404 cuando el producto no existe y no consulta el código ni guarda")
    void failsWhenProductDoesNotExist() {
        when(repository.findById(99L)).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(99L, 0L, command("ELE-01")))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(ProductNotFoundException.class)
                        .hasMessageContaining("99"))
                .verify();

        verify(repository, never()).findByCode(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("falla con conflicto cuando el código pertenece a otro producto")
    void failsWhenCodeBelongsToAnotherProduct() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.findByCode("ROP-02")).thenReturn(Mono.just(product(2L, "ROP-02", "Polo")));

        StepVerifier.create(service.execute(1L, 0L, command("ROP-02")))
                .expectError(DuplicateProductCodeException.class)
                .verify();

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("regla de negocio: rechaza un stock negativo y no guarda")
    void failsWhenUpdatedDataBreaksBusinessRule() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        ProductCommand invalid = new ProductCommand("ELE-01", "Audífonos", BRAND, Category.ELECTRONICA,
                null, new BigDecimal("500.00"), -5);

        StepVerifier.create(service.execute(1L, 0L, invalid))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(InvalidProductException.class)
                        .hasMessageContaining("stock"))
                .verify();

        verify(repository, never()).findByCode(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("propaga el error si la base falla al guardar")
    void propagatesErrorWhenSaveFails() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));
        when(repository.findByCode("ELE-01")).thenReturn(Mono.empty());
        when(repository.save(any())).thenReturn(Mono.error(new IllegalStateException("db down")));

        StepVerifier.create(service.execute(1L, 0L, command("ELE-01")))
                .expectErrorMessage("db down")
                .verify();
    }

    @Test
    @DisplayName("es perezoso: sin suscripción no valida el código ni guarda")
    void isLazyUntilSubscription() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos")));

        Mono<Product> pipeline = service.execute(1L, 0L, command("ELE-01"));

        verify(repository, never()).findByCode(anyString());
        verify(repository, never()).save(any());
        assertThat(pipeline).isNotNull();
    }

    // ---------- Concurrencia optimista ----------

    @Test
    @DisplayName("concurrencia: rechaza con 412 si la versión enviada ya no es la actual y no guarda")
    void failsWhenVersionIsStale() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos", 3L)));

        StepVerifier.create(service.execute(1L, 2L, command("ELE-01")))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(ProductVersionConflictException.class)
                        .hasMessageContaining("versión enviada: 2"))
                .verify();

        verify(repository, never()).findByCode(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("concurrencia: con la versión correcta guarda conservando esa versión (la base la incrementa)")
    void savesWithTheVersionThatWasRead() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos", 3L)));
        when(repository.findByCode("ELE-01")).thenReturn(Mono.empty());
        saveEchoesArgument();

        StepVerifier.create(service.execute(1L, 3L, command("ELE-01"))).expectNextCount(1).verifyComplete();

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().version()).isEqualTo(3L);
    }

    @Test
    @DisplayName("concurrencia: propaga el bloqueo optimista si otra operación guardó entre la lectura y el guardado")
    void propagatesOptimisticLockFromDatabase() {
        when(repository.findById(1L)).thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos", 0L)));
        when(repository.findByCode("ELE-01")).thenReturn(Mono.empty());
        when(repository.save(any())).thenReturn(Mono.error(new OptimisticLockingFailureException("version changed")));

        StepVerifier.create(service.execute(1L, 0L, command("ELE-01")))
                .expectError(OptimisticLockingFailureException.class)
                .verify();
    }
}
