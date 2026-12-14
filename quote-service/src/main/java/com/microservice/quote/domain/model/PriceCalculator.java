package com.microservice.quote.domain.model;

import com.microservice.quote.domain.exception.InvalidQuoteException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Regla de negocio de la cotización:
 * <ul>
 *   <li>Cantidad entre 1 y 1000 unidades, y nunca más que el stock disponible.</li>
 *   <li>Tipo de cliente: REGULAR paga el precio de lista, FRECUENTE ×0.95 y MAYORISTA ×0.90.</li>
 *   <li>Descuento por volumen: 5% desde 10 unidades y 10% desde 50.</li>
 * </ul>
 * Precio unitario = precio de lista × factor del cliente × (1 − descuento por volumen).
 */
public final class PriceCalculator {

    public static final int MIN_QUANTITY = 1;
    public static final int MAX_QUANTITY = 1000;

    private PriceCalculator() {
    }

    /** Precio unitario cotizado, redondeado a 2 decimales. */
    public static BigDecimal unitPrice(CatalogProduct product, int quantity, CustomerType customerType) {
        validate(product, quantity, customerType);
        BigDecimal factor = customerType.priceFactor().multiply(BigDecimal.ONE.subtract(volumeDiscount(quantity)));
        return product.price().multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    /** Total a pagar por todas las unidades. */
    public static BigDecimal total(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal volumeDiscount(int quantity) {
        if (quantity >= 50) {
            return new BigDecimal("0.10");
        }
        return quantity >= 10 ? new BigDecimal("0.05") : BigDecimal.ZERO;
    }

    private static void validate(CatalogProduct product, int quantity, CustomerType customerType) {
        if (quantity < MIN_QUANTITY || quantity > MAX_QUANTITY) {
            throw new InvalidQuoteException("La cantidad debe estar entre " + MIN_QUANTITY + " y " + MAX_QUANTITY);
        }
        if (quantity > product.stock()) {
            throw new InvalidQuoteException("Stock insuficiente: solo hay " + product.stock()
                    + " unidades de " + product.code());
        }
        if (Objects.isNull(customerType)) {
            throw new InvalidQuoteException("El tipo de cliente es obligatorio");
        }
    }
}
