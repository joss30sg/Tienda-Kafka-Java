package com.microservice.quote.infrastructure.persistence;

import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;
import com.microservice.quote.domain.port.QuoteRepositoryPort;
import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Adaptador R2DBC de cotizaciones. */
@Repository
public class R2dbcQuoteRepository implements QuoteRepositoryPort {

    private static final String COLUMNS = "id, product_id, product_code, product_name, brand, category, "
            + "quantity, customer_type, list_price, unit_price, total, requested_by, created_at";

    private final DatabaseClient database;

    public R2dbcQuoteRepository(DatabaseClient database) {
        this.database = database;
    }

    @Override
    public Mono<Quote> save(Quote quote) {
        return database.sql("INSERT INTO quotes (" + COLUMNS + ") VALUES (:id, :productId, :code, :name, :brand, "
                        + ":category, :quantity, :customerType, :listPrice, :unitPrice, :total, :requestedBy, :createdAt)")
                .bind("id", quote.id())
                .bind("productId", quote.productId())
                .bind("code", quote.productCode())
                .bind("name", quote.productName())
                .bind("brand", quote.brand())
                .bind("category", quote.category().name())
                .bind("quantity", quote.quantity())
                .bind("customerType", quote.customerType().name())
                .bind("listPrice", quote.listPrice())
                .bind("unitPrice", quote.unitPrice())
                .bind("total", quote.total())
                .bind("requestedBy", quote.requestedBy())
                .bind("createdAt", quote.createdAt())
                .fetch()
                .rowsUpdated()
                .thenReturn(quote);
    }

    @Override
    public Mono<Quote> findById(String id) {
        return database.sql("SELECT " + COLUMNS + " FROM quotes WHERE id = :id")
                .bind("id", id)
                .map(R2dbcQuoteRepository::toQuote)
                .one();
    }

    private static Quote toQuote(Readable row) {
        return new Quote(
                row.get("id", String.class),
                row.get("product_id", Long.class),
                row.get("product_code", String.class),
                row.get("product_name", String.class),
                row.get("brand", String.class),
                Category.valueOf(row.get("category", String.class)),
                row.get("quantity", Integer.class),
                CustomerType.valueOf(row.get("customer_type", String.class)),
                row.get("list_price", BigDecimal.class),
                row.get("unit_price", BigDecimal.class),
                row.get("total", BigDecimal.class),
                row.get("requested_by", String.class),
                row.get("created_at", LocalDateTime.class));
    }
}
