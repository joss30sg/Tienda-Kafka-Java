package com.microservice.quote.infrastructure.persistence;

import com.microservice.quote.PostgresTestDatabase;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Adaptadores R2DBC contra PostgreSQL real (Testcontainers) con el esquema del servicio. */
@DisplayName("Repositorios R2DBC")
class R2dbcRepositoriesTest {

    private R2dbcCatalogRepository catalog;
    private R2dbcQuoteRepository quotes;

    @BeforeEach
    void setUp() {
        DatabaseClient database = PostgresTestDatabase.freshWithSchema("repos").client();
        catalog = new R2dbcCatalogRepository(database);
        quotes = new R2dbcQuoteRepository(database);
    }

    private static CatalogProduct product(long id, String code, String price, long version, boolean active) {
        return new CatalogProduct(id, code, "Producto " + code, "Sonora", Category.ELECTRONICA,
                new BigDecimal(price), 40, version, active);
    }

    @Test
    void savesAndReadsAProduct() {
        CatalogProduct product = product(1L, "ELE-01", "100.00", 0, true);

        StepVerifier.create(catalog.save(product).then(catalog.findById(1L)))
                .assertNext(found -> {
                    assertThat(found).usingRecursiveComparison().ignoringFields("price").isEqualTo(product);
                    assertThat(found.price()).isEqualByComparingTo("100.00");
                })
                .verifyComplete();
    }

    @Test
    void savingAgainReplacesTheProduct() {
        StepVerifier.create(catalog.save(product(1L, "ELE-01", "100.00", 0, true))
                        .then(catalog.save(product(1L, "ELE-01", "120.00", 1, true)))
                        .then(catalog.findById(1L)))
                .assertNext(found -> {
                    assertThat(found.version()).isEqualTo(1);
                    assertThat(found.price()).isEqualByComparingTo("120.00");
                })
                .verifyComplete();
    }

    @Test
    void inactiveProductsAreNotQuotableNorListed() {
        StepVerifier.create(catalog.save(product(1L, "ELE-02", "50.00", 0, true))
                        .then(catalog.save(product(2L, "ELE-01", "60.00", 0, true)))
                        .then(catalog.save(product(3L, "ELE-03", "70.00", 4, false)))
                        .thenMany(catalog.findAllActive().map(CatalogProduct::code)))
                .expectNext("ELE-01", "ELE-02")
                .verifyComplete();

        StepVerifier.create(catalog.findActiveByCode("ELE-03")).verifyComplete();
        StepVerifier.create(catalog.findActiveByCode("ELE-01"))
                .assertNext(found -> assertThat(found.productId()).isEqualTo(2L))
                .verifyComplete();
        StepVerifier.create(catalog.findById(3L))
                .assertNext(found -> assertThat(found.active()).isFalse())
                .verifyComplete();
    }

    @Test
    void savesAndReadsAQuote() {
        Quote quote = new Quote("q-1", 3L, "ELE-03", "Audífonos", "Sonora", Category.ELECTRONICA, 12,
                CustomerType.FRECUENTE, new BigDecimal("100.00"), new BigDecimal("90.25"),
                new BigDecimal("1083.00"), "analista", LocalDateTime.of(2026, 12, 14, 10, 0));

        StepVerifier.create(quotes.save(quote).then(quotes.findById("q-1")))
                .assertNext(found -> {
                    assertThat(found).usingRecursiveComparison()
                            .ignoringFields("listPrice", "unitPrice", "total").isEqualTo(quote);
                    assertThat(found.total()).isEqualByComparingTo("1083.00");
                })
                .verifyComplete();

        StepVerifier.create(quotes.findById("no-existe")).verifyComplete();
    }
}
