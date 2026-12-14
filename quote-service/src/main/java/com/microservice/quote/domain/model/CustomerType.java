package com.microservice.quote.domain.model;

import java.math.BigDecimal;

/** Tipo de cliente que pide la cotización; cada uno paga un porcentaje distinto del precio de lista. */
public enum CustomerType {
    /** Paga el precio de lista. */
    REGULAR(new BigDecimal("1.00")),
    /** Cliente frecuente: 5% de descuento. */
    FRECUENTE(new BigDecimal("0.95")),
    /** Mayorista: 10% de descuento. */
    MAYORISTA(new BigDecimal("0.90"));

    private final BigDecimal priceFactor;

    CustomerType(BigDecimal priceFactor) {
        this.priceFactor = priceFactor;
    }

    public BigDecimal priceFactor() {
        return priceFactor;
    }
}
