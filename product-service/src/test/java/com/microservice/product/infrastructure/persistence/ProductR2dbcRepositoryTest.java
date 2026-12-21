package com.microservice.product.infrastructure.persistence;

import com.microservice.product.PostgresTestDatabase;
import com.microservice.product.domain.model.Category;
import com.microservice.product.infrastructure.config.R2dbcConfiguration;
import io.r2dbc.spi.ConnectionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.r2dbc.connection.init.ConnectionFactoryInitializer;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repositorio R2DBC contra PostgreSQL real (Testcontainers): valida las consultas derivadas y que las
 * restricciones del schema.sql (UNIQUE y CHECK) protegen los datos aunque se salte la capa de dominio.
 */
@DataR2dbcTest
class ProductR2dbcRepositoryTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.named("repository").register(registry);
    }

    /** Reutiliza el inicializador de producción para crear la tabla desde schema.sql. */
    @TestConfiguration
    static class SchemaConfig {
        @Bean
        ConnectionFactoryInitializer databaseInitializer(ConnectionFactory connectionFactory) {
            return new R2dbcConfiguration().databaseInitializer(connectionFactory, new ClassPathResource("schema.sql"));
        }
    }

    @Autowired
    private ProductR2dbcRepository repository;

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);

    private static ProductEntity entity(String code, String price, String stock) {
        return named(code, "Audífonos inalámbricos", price, stock);
    }

    private static ProductEntity named(String code, String name, String price, String stock) {
        return new ProductEntity(null, code, name, "Sonora", Category.ELECTRONICA,
                "Descripción", new BigDecimal(price), Integer.valueOf(stock), NOW, NOW, null);
    }

    private static ProductEntity withName(ProductEntity entity, String name) {
        return new ProductEntity(entity.id(), entity.code(), name, entity.brand(), entity.category(),
                entity.description(), entity.price(), entity.stock(),
                entity.createdAt(), entity.updatedAt(), entity.version());
    }

    @Test
    void findPageOrdersByNameIgnoringCaseAndPaginatesInTheDatabase() {
        Flux<ProductEntity> inserts = Flux.just(
                        named("C-1", "yogur", "10", "1000"), named("C-2", "Arroz", "10", "1000"),
                        named("C-3", "Hogar", "10", "1000"), named("C-4", "sandalias", "10", "1000"))
                .concatMap(repository::save);

        StepVerifier.create(inserts.thenMany(repository.findPage(0, 2)).map(ProductEntity::name))
                .expectNext("Arroz", "Hogar")
                .verifyComplete();
        StepVerifier.create(repository.findPage(2, 2).map(ProductEntity::name))
                .expectNext("sandalias", "yogur")
                .verifyComplete();
        StepVerifier.create(repository.count()).expectNext(4L).verifyComplete();
    }

    @Test
    void findAllOrderedStreamsEveryRowByNameIgnoringCase() {
        Flux<ProductEntity> inserts = Flux.just(
                        named("D-1", "yogur", "10", "1000"), named("D-2", "Arroz", "10", "1000"),
                        named("D-3", "sandalias", "10", "1000"))
                .concatMap(repository::save);

        StepVerifier.create(inserts.thenMany(repository.findAllOrdered()).map(ProductEntity::name))
                .expectNext("Arroz", "sandalias", "yogur")
                .verifyComplete();
    }

    @Test
    void insertStartsAtVersionZeroAndEachUpdateIncrementsIt() {
        StepVerifier.create(repository.save(entity("VER-01", "10.00", "1000"))
                        .flatMap(saved -> {
                            assertThat(saved.version()).isZero();
                            return repository.save(withName(saved, "Audífonos v2"));
                        }))
                .assertNext(updated -> assertThat(updated.version()).isEqualTo(1L))
                .verifyComplete();
    }

    @Test
    void optimisticLockRejectsUpdateWithStaleVersion() {
        StepVerifier.create(repository.save(entity("VER-02", "10.00", "1000"))
                        .flatMap(original -> repository.save(withName(original, "Cambio de A"))
                                .then(repository.save(withName(original, "Cambio de B con versión vieja")))))
                .expectError(OptimisticLockingFailureException.class)
                .verify();
    }

    @BeforeEach
    void cleanTable() {
        StepVerifier.create(repository.deleteAll()).verifyComplete();
    }

    @Test
    void savesAndFindsByCode() {
        StepVerifier.create(repository.save(entity("ELE-01", "45.90", "100000"))
                        .then(repository.findByCode("ELE-01")))
                .assertNext(found -> {
                    assertThat(found.id()).isNotNull();
                    assertThat(found.category()).isEqualTo(Category.ELECTRONICA);
                    assertThat(found.price()).isEqualByComparingTo("45.90");
                    assertThat(found.stock()).isEqualTo(100000);
                })
                .verifyComplete();
    }

    @Test
    void existsByCodeReflectsStoredData() {
        StepVerifier.create(repository.existsByCode("ELE-01")).expectNext(false).verifyComplete();

        StepVerifier.create(repository.save(entity("ELE-01", "45.90", "100000"))
                        .then(repository.existsByCode("ELE-01")))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void uniqueConstraintRejectsDuplicateCode() {
        StepVerifier.create(repository.save(entity("ELE-01", "45.90", "100000"))
                        .then(repository.save(entity("ELE-01", "10.00", "5000"))))
                .expectError(DataIntegrityViolationException.class)
                .verify();
    }

    @Test
    void checkConstraintRejectsNegativeStock() {
        StepVerifier.create(repository.save(entity("ELE-02", "500.00", "-1")))
                .expectError(DataIntegrityViolationException.class)
                .verify();
    }
}
