package com.microservice.quote.infrastructure.web;

import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record QuoteResponse(
        String id,
        String productCode,
        String productName,
        String brand,
        Category category,
        int quantity,
        CustomerType customerType,
        BigDecimal listPrice,
        BigDecimal unitPrice,
        BigDecimal total,
        String requestedBy,
        LocalDateTime createdAt) {

    static QuoteResponse from(Quote quote) {
        return new QuoteResponse(quote.id(), quote.productCode(), quote.productName(), quote.brand(),
                quote.category(), quote.quantity(), quote.customerType(), quote.listPrice(),
                quote.unitPrice(), quote.total(), quote.requestedBy(), quote.createdAt());
    }
}
