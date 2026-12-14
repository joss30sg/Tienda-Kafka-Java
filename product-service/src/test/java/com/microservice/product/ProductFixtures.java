package com.microservice.product;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

public final class ProductFixtures {

    public static final Instant FIXED_INSTANT = Instant.parse("2026-01-01T10:00:00Z");
    public static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
    public static final LocalDateTime NOW = LocalDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
    public static final LocalDateTime CREATED = NOW.minusDays(10);

    public static final String BRAND = "Sonora";
    public static final BigDecimal PRICE = new BigDecimal("45.90");
    public static final Integer STOCK = 120;

    private ProductFixtures() {
    }

    public static ProductCommand command(String code) {
        return new ProductCommand(code, "Audífonos inalámbricos", BRAND, Category.ELECTRONICA,
                "Bluetooth 5.3, 30 horas de batería", PRICE, STOCK);
    }

    /** Producto guardado en su versión inicial (0). */
    public static Product product(Long id, String code, String name) {
        return product(id, code, name, 0L);
    }

    public static Product product(Long id, String code, String name, Long version) {
        return new Product(id, code, name, BRAND, Category.ELECTRONICA, "Descripción",
                PRICE, STOCK, CREATED, CREATED, version);
    }
}
