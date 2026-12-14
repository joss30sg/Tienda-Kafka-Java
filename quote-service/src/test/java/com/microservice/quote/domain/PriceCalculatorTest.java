package com.microservice.quote.domain;

import com.microservice.quote.domain.exception.InvalidQuoteException;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.PriceCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PriceCalculator · regla de precio de la cotización")
class PriceCalculatorTest {

    private static CatalogProduct product(String price, int stock) {
        return new CatalogProduct(1L, "P-1", "Producto", "Marca", Category.ELECTRONICA,
                new BigDecimal(price), stock, 0L, true);
    }

    @ParameterizedTest(name = "{0}, {1} unidades -> {2}")
    @CsvSource({
            // Tipo de cliente, sin descuento por volumen
            "REGULAR,    1, 100.00",
            "FRECUENTE,  1,  95.00",
            "MAYORISTA,  1,  90.00",
            // Descuento por volumen: 5% desde 10 unidades, 10% desde 50
            "REGULAR,    9, 100.00",
            "REGULAR,   10,  95.00",
            "REGULAR,   50,  90.00",
            // Ambos se combinan
            "FRECUENTE, 12,  90.25",
            "MAYORISTA, 50,  81.00"
    })
    void appliesCustomerFactorAndVolumeDiscount(CustomerType customer, int quantity, String expected) {
        assertThat(PriceCalculator.unitPrice(product("100.00", 500), quantity, customer))
                .isEqualByComparingTo(expected);
    }

    @Test
    void roundsToTwoDecimals() {
        assertThat(PriceCalculator.unitPrice(product("45.90", 500), 12, CustomerType.FRECUENTE))
                .isEqualByComparingTo("41.42");
    }

    @Test
    void totalIsUnitPriceTimesQuantity() {
        assertThat(PriceCalculator.total(new BigDecimal("90.25"), 12)).isEqualByComparingTo("1083.00");
    }

    @ParameterizedTest(name = "cantidad {0}")
    @ValueSource(ints = {0, -1, 1001})
    void rejectsQuantityOutOfRange(int quantity) {
        assertThatThrownBy(() -> PriceCalculator.unitPrice(product("50.00", 5000), quantity, CustomerType.REGULAR))
                .isInstanceOf(InvalidQuoteException.class)
                .hasMessageContaining("cantidad");
    }

    @Test
    void rejectsQuantityAboveStock() {
        assertThatThrownBy(() -> PriceCalculator.unitPrice(product("50.00", 5), 6, CustomerType.REGULAR))
                .isInstanceOf(InvalidQuoteException.class)
                .hasMessageContaining("Stock insuficiente");
    }

    @Test
    void acceptsQuantityEqualToStock() {
        assertThat(PriceCalculator.unitPrice(product("50.00", 5), 5, CustomerType.REGULAR))
                .isEqualByComparingTo("50.00");
    }

    @Test
    void rejectsMissingCustomerType() {
        assertThatThrownBy(() -> PriceCalculator.unitPrice(product("50.00", 5), 1, null))
                .isInstanceOf(InvalidQuoteException.class)
                .hasMessageContaining("tipo de cliente");
    }
}
