package com.microservice.quote.application.dto;

import com.microservice.quote.domain.model.CustomerType;

/** Pedido de cotización: producto, cantidad, tipo de cliente y usuario que la solicita. */
public record QuoteCommand(String productCode, int quantity, CustomerType customerType, String requestedBy) {
}
