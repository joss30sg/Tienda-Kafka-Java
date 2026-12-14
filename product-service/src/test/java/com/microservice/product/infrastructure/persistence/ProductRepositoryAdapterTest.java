package com.microservice.product.infrastructure.persistence;

import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.STOCK;
import static com.microservice.product.ProductFixtures.CREATED;
import static com.microservice.product.ProductFixtures.BRAND;
import static com.microservice.product.ProductFixtures.PRICE;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductRepositoryAdapterTest {

    @Mock
    private ProductR2dbcRepository repository;

    @InjectMocks
    private ProductRepositoryAdapter adapter;

    private static ProductEntity entity(Long id, String code) {
        return new ProductEntity(id, code, "Audífonos inalámbricos", BRAND, Category.ELECTRONICA,
                "Descripción", PRICE, STOCK, CREATED, CREATED, 0L);
    }

    @Test
    void saveMapsDomainToEntityAndBackIncludingVersion() {
        when(repository.save(any(ProductEntity.class)))
                .thenAnswer(inv -> {
                    ProductEntity e = inv.getArgument(0);
                    return Mono.just(new ProductEntity(10L, e.code(), e.name(), e.brand(), e.category(),
                            e.description(), e.price(), e.stock(),
                            e.createdAt(), e.updatedAt(), 0L));
                });

        StepVerifier.create(adapter.save(product(null, "ELE-01", "Audífonos inalámbricos", null)))
                .assertNext(saved -> {
                    assertThat(saved.id()).isEqualTo(10L);
                    assertThat(saved.code()).isEqualTo("ELE-01");
                    assertThat(saved.brand()).isEqualTo(BRAND);
                    assertThat(saved.stock()).isEqualByComparingTo(STOCK);
                    assertThat(saved.version()).isZero();
                })
                .verifyComplete();
    }

    @Test
    void findPageDelegatesOffsetAndLimitAndMapsEveryEntity() {
        when(repository.findPage(20, 10)).thenReturn(Flux.just(entity(1L, "A-1"), entity(2L, "A-2")));

        StepVerifier.create(adapter.findPage(20, 10).map(Product::code))
                .expectNext("A-1", "A-2")
                .verifyComplete();
    }

    @Test
    void findAllOrderedMapsEveryEntityKeepingTheOrder() {
        when(repository.findAllOrdered()).thenReturn(Flux.just(entity(2L, "B-2"), entity(1L, "A-1")));

        StepVerifier.create(adapter.findAllOrdered().map(Product::code))
                .expectNext("B-2", "A-1")
                .verifyComplete();
    }

    @Test
    void countDelegatesToRepository() {
        when(repository.count()).thenReturn(Mono.just(7L));

        StepVerifier.create(adapter.count()).expectNext(7L).verifyComplete();
    }

    @Test
    void findByIdReturnsEmptyWhenMissing() {
        when(repository.findById(5L)).thenReturn(Mono.empty());

        StepVerifier.create(adapter.findById(5L)).verifyComplete();
    }

    @Test
    void findByCodeAndExistsDelegateToRepository() {
        when(repository.findByCode("A-1")).thenReturn(Mono.just(entity(1L, "A-1")));
        when(repository.existsByCode("A-1")).thenReturn(Mono.just(true));

        StepVerifier.create(adapter.findByCode("A-1").map(Product::id)).expectNext(1L).verifyComplete();
        StepVerifier.create(adapter.existsByCode("A-1")).expectNext(true).verifyComplete();
    }

    @Test
    void deleteByIdDelegatesToRepository() {
        when(repository.deleteById(3L)).thenReturn(Mono.empty());

        StepVerifier.create(adapter.deleteById(3L)).verifyComplete();

        verify(repository).deleteById(3L);
    }
}
