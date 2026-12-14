package com.microservice.product.domain.model;

import com.microservice.product.domain.exception.InvalidProductException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);
    private static final BigDecimal PRICE = new BigDecimal("149.90");
    private static final Integer STOCK = 120;

    private static Product create(String name, String brand, Category category, BigDecimal price, Integer stock) {
        return Product.create("ELE-01", name, brand, category, null, price, stock, NOW);
    }

    @Test
    @DisplayName("create normaliza el código y asigna las fechas")
    void createNormalizesData() {
        Product product = Product.create(" ele-01 ", "  Audífonos inalámbricos ", " Sonora ",
                Category.ELECTRONICA, " Bluetooth 5.3 ", PRICE, STOCK, NOW);

        assertThat(product.id()).isNull();
        assertThat(product.code()).isEqualTo("ELE-01");
        assertThat(product.name()).isEqualTo("Audífonos inalámbricos");
        assertThat(product.brand()).isEqualTo("Sonora");
        assertThat(product.description()).isEqualTo("Bluetooth 5.3");
        assertThat(product.createdAt()).isEqualTo(NOW);
        assertThat(product.updatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("update conserva id, fecha de creación y versión, y no muta el original")
    void updateKeepsIdentity() {
        Product original = new Product(5L, "ELE-01", "Audífonos", "Sonora", Category.ELECTRONICA, null,
                PRICE, STOCK, NOW, NOW, 3L);
        LocalDateTime later = NOW.plusDays(1);

        Product updated = original.update("ROP-02", "Polo deportivo", "Andes Sport", Category.ROPA,
                "Algodón pima", new BigDecimal("59.90"), 300, later);

        assertThat(updated.id()).isEqualTo(5L);
        assertThat(updated.createdAt()).isEqualTo(NOW);
        assertThat(updated.updatedAt()).isEqualTo(later);
        assertThat(updated.category()).isEqualTo(Category.ROPA);
        assertThat(updated.stock()).isEqualTo(300);
        assertThat(updated.version()).isEqualTo(3L);
        assertThat(original.name()).isEqualTo("Audífonos");
    }

    @Test
    @DisplayName("un producto nuevo no tiene versión hasta que se guarda")
    void newProductHasNoVersion() {
        assertThat(create("Audífonos", "Sonora", Category.ELECTRONICA, PRICE, STOCK).version()).isNull();
    }

    @Test
    @DisplayName("hasVersion compara la versión guardada con la que envió el cliente")
    void hasVersionComparesExpectedVersion() {
        Product stored = new Product(1L, "ELE-01", "Audífonos", "Sonora", Category.ELECTRONICA, null,
                PRICE, STOCK, NOW, NOW, 2L);

        assertThat(stored.hasVersion(2L)).isTrue();
        assertThat(stored.hasVersion(1L)).isFalse();
        assertThat(create("Audífonos", "Sonora", Category.ELECTRONICA, PRICE, STOCK).hasVersion(0L)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void rejectsBlankName(String name) {
        assertThatThrownBy(() -> create(name, "Sonora", Category.ELECTRONICA, PRICE, STOCK))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("name");
    }

    @Test
    void rejectsBlankBrand() {
        assertThatThrownBy(() -> create("Audífonos", " ", Category.ELECTRONICA, PRICE, STOCK))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("brand");
    }

    @Test
    void rejectsMissingCategory() {
        assertThatThrownBy(() -> create("Audífonos", "Sonora", null, PRICE, STOCK))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("category");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.00"})
    void rejectsNonPositivePrice(String price) {
        assertThatThrownBy(() -> create("Audífonos", "Sonora", Category.ELECTRONICA, new BigDecimal(price), STOCK))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("price");
    }

    @Test
    void rejectsNullStock() {
        assertThatThrownBy(() -> create("Audífonos", "Sonora", Category.ELECTRONICA, PRICE, null))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("stock");
    }

    @Test
    @DisplayName("el stock no puede ser negativo")
    void rejectsNegativeStock() {
        assertThatThrownBy(() -> create("Audífonos", "Sonora", Category.ELECTRONICA, PRICE, -1))
                .isInstanceOf(InvalidProductException.class)
                .hasMessageContaining("stock");
    }

    @Test
    @DisplayName("un producto agotado (stock 0) es válido")
    void acceptsZeroStock() {
        assertThat(create("Audífonos", "Sonora", Category.ELECTRONICA, PRICE, 0).stock()).isZero();
    }
}
