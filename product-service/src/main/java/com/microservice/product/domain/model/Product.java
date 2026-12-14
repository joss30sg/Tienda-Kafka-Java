package com.microservice.product.domain.model;

import com.microservice.product.domain.exception.InvalidProductException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Producto que vende la tienda.
 * Entidad de dominio inmutable, sin dependencias de frameworks:
 * toda modificación devuelve una nueva instancia.
 *
 * @param code     código único del producto (p. ej. ELE-AUD-01)
 * @param brand    marca del producto
 * @param category categoría del producto
 * @param price    precio unitario de venta
 * @param stock    unidades disponibles (cero o más)
 * @param version  versión para control de concurrencia optimista ({@code null} si aún no se guardó)
 */
public record Product(
        Long id,
        String code,
        String name,
        String brand,
        Category category,
        String description,
        BigDecimal price,
        Integer stock,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long version) {

    public Product {
        code = requireText(code, "code").toUpperCase(Locale.ROOT);
        name = requireText(name, "name");
        brand = requireText(brand, "brand");
        category = Optional.ofNullable(category)
                .orElseThrow(() -> new InvalidProductException("El campo 'category' es obligatorio"));
        description = Optional.ofNullable(description).map(String::trim).orElse(null);
        price = requirePositive(price, "price");
        stock = requireNotNegative(stock, "stock");
    }

    public static Product create(String code, String name, String brand, Category category,
                                 String description, BigDecimal price,
                                 Integer stock, LocalDateTime now) {
        return new Product(null, code, name, brand, category, description,
                price, stock, now, now, null);
    }

    /** Nueva versión del producto: conserva id, fecha de creación y versión (la incrementa la persistencia). */
    public Product update(String code, String name, String brand, Category category,
                          String description, BigDecimal price,
                          Integer stock, LocalDateTime now) {
        return new Product(id, code, name, brand, category, description,
                price, stock, createdAt, now, version);
    }

    /** {@code true} si el cliente trabajó sobre la misma versión que está guardada. */
    public boolean hasVersion(long expectedVersion) {
        return Objects.equals(version, expectedVersion);
    }

    private static String requireText(String value, String field) {
        return Optional.ofNullable(value)
                .map(String::trim)
                .filter(text -> !text.isEmpty())
                .orElseThrow(() -> new InvalidProductException("El campo '" + field + "' es obligatorio"));
    }

    private static Integer requireNotNegative(Integer value, String field) {
        return Optional.ofNullable(value)
                .filter(amount -> amount >= 0)
                .orElseThrow(() -> new InvalidProductException("El campo '" + field + "' no puede ser negativo"));
    }

    private static BigDecimal requirePositive(BigDecimal value, String field) {
        return Optional.ofNullable(value)
                .filter(amount -> amount.signum() > 0)
                .orElseThrow(() -> new InvalidProductException("El campo '" + field + "' debe ser mayor que cero"));
    }
}
