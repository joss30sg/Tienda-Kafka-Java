package com.microservice.quote.application;

import com.microservice.quote.application.dto.ProductChange;
import com.microservice.quote.application.dto.ProductChange.ChangeType;
import com.microservice.quote.application.usecase.ApplyProductChangeService;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ApplyProductChangeService · catálogo idempotente por versión")
class ApplyProductChangeServiceTest {

    /** Catálogo en memoria: prueba el comportamiento real del caso de uso, no llamadas a mocks. */
    private final Map<Long, CatalogProduct> store = new HashMap<>();
    private ApplyProductChangeService service;

    @BeforeEach
    void setUp() {
        CatalogRepositoryPort catalog = new CatalogRepositoryPort() {
            public Mono<CatalogProduct> findById(Long id) { return Mono.justOrEmpty(store.get(id)); }
            public Mono<CatalogProduct> findActiveByCode(String code) { return Mono.empty(); }
            public Flux<CatalogProduct> findAllActive() { return Flux.fromIterable(store.values()); }
            public Mono<Void> save(CatalogProduct p) { store.put(p.productId(), p); return Mono.empty(); }
        };
        service = new ApplyProductChangeService(catalog);
    }

    private static ProductChange change(ChangeType type, long version, String price) {
        return new ProductChange("evt-" + version, type, 7L, "ELE-07", "Audífonos", "Sonora",
                Category.ELECTRONICA, new BigDecimal(price), 80, version);
    }

    @Test
    void createsTheProductTheFirstTime() {
        StepVerifier.create(service.execute(change(ChangeType.CREATED, 0, "40.00"))).expectNext(true).verifyComplete();

        assertThat(store.get(7L).active()).isTrue();
        assertThat(store.get(7L).price()).isEqualByComparingTo("40.00");
    }

    @Test
    void aDeletionWithoutStockLeavesTheProductInactiveWithZeroStock() {
        service.execute(change(ChangeType.CREATED, 0, "40.00")).block();
        ProductChange deletion = new ProductChange("evt-del", ChangeType.DELETED, 7L, "ELE-07", null, null,
                Category.ELECTRONICA, new BigDecimal("40.00"), null, 1);

        StepVerifier.create(service.execute(deletion)).expectNext(true).verifyComplete();

        assertThat(store.get(7L).active()).isFalse();
        assertThat(store.get(7L).stock()).isZero();
        assertThat(store.get(7L).version()).isEqualTo(1L);
    }

    @Test
    void appliesANewerVersion() {
        service.execute(change(ChangeType.CREATED, 0, "40.00")).block();

        StepVerifier.create(service.execute(change(ChangeType.UPDATED, 1, "45.00"))).expectNext(true).verifyComplete();

        assertThat(store.get(7L).price()).isEqualByComparingTo("45.00");
        assertThat(store.get(7L).version()).isEqualTo(1L);
    }

    @Test
    void ignoresARepeatedEvent() {
        service.execute(change(ChangeType.UPDATED, 3, "45.00")).block();

        StepVerifier.create(service.execute(change(ChangeType.UPDATED, 3, "99.00"))).expectNext(false).verifyComplete();

        assertThat(store.get(7L).price()).isEqualByComparingTo("45.00");
    }

    @Test
    void ignoresAnOutOfOrderOlderEvent() {
        service.execute(change(ChangeType.UPDATED, 5, "50.00")).block();

        StepVerifier.create(service.execute(change(ChangeType.UPDATED, 4, "10.00"))).expectNext(false).verifyComplete();

        assertThat(store.get(7L).price()).isEqualByComparingTo("50.00");
    }

    @Test
    void deleteDeactivatesAndALateUpdateCannotRevive() {
        service.execute(change(ChangeType.CREATED, 0, "40.00")).block();
        service.execute(change(ChangeType.DELETED, 2, "40.00")).block();

        StepVerifier.create(service.execute(change(ChangeType.UPDATED, 1, "45.00"))).expectNext(false).verifyComplete();

        assertThat(store.get(7L).active()).isFalse();
        assertThat(store.get(7L).version()).isEqualTo(2L);
    }
}
