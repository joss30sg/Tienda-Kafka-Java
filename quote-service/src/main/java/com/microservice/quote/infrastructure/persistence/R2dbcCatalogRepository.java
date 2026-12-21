package com.microservice.quote.infrastructure.persistence;

import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;

/** Adaptador R2DBC del catálogo local. */
@Repository
public class R2dbcCatalogRepository implements CatalogRepositoryPort {

    private static final String COLUMNS = "product_id, code, name, brand, category, price, stock, version, active";

    private final DatabaseClient database;

    public R2dbcCatalogRepository(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<CatalogProduct> findById(Long productId) {
        return database.sql("SELECT " + COLUMNS + " FROM catalog_products WHERE product_id = :id")
                .bind("id", productId)
                .map(R2dbcCatalogRepository::toProduct)
                .one();
    }

    @Override
    public Mono<CatalogProduct> findActiveByCode(String code) {
        return database.sql("SELECT " + COLUMNS + " FROM catalog_products WHERE code = :code AND active = TRUE")
                .bind("code", code)
                .map(R2dbcCatalogRepository::toProduct)
                .first();
    }

    @Override
    public Flux<CatalogProduct> findAllActive() {
        return database.sql("SELECT " + COLUMNS + " FROM catalog_products WHERE active = TRUE ORDER BY code")
                .map(R2dbcCatalogRepository::toProduct)
                .all();
    }

    @Override
    public Mono<Void> save(CatalogProduct product) {
        // Inserta o reemplaza en una sola sentencia (upsert estándar de PostgreSQL)
        return database.sql("INSERT INTO catalog_products (" + COLUMNS + ") VALUES "
                        + "(:id, :code, :name, :brand, :category, :price, :stock, :version, :active) "
                        + "ON CONFLICT (product_id) DO UPDATE SET code = EXCLUDED.code, name = EXCLUDED.name, "
                        + "brand = EXCLUDED.brand, category = EXCLUDED.category, price = EXCLUDED.price, "
                        + "stock = EXCLUDED.stock, version = EXCLUDED.version, active = EXCLUDED.active")
                .bind("id", product.productId())
                .bind("code", product.code())
                .bind("name", product.name())
                .bind("brand", product.brand())
                .bind("category", product.category().name())
                .bind("price", product.price())
                .bind("stock", product.stock())
                .bind("version", product.version())
                .bind("active", product.active())
                .fetch()
                .rowsUpdated()
                .then();
    }

    private static CatalogProduct toProduct(Readable row) {
        return new CatalogProduct(
                row.get("product_id", Long.class),
                row.get("code", String.class),
                row.get("name", String.class),
                row.get("brand", String.class),
                Category.valueOf(row.get("category", String.class)),
                row.get("price", BigDecimal.class),
                row.get("stock", Integer.class),
                row.get("version", Long.class),
                Boolean.TRUE.equals(row.get("active", Boolean.class)));
    }
}
