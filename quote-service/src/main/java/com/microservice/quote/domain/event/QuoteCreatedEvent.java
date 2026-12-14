package com.microservice.quote.domain.event;

import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Evento que anuncia una cotización nueva (por ejemplo, para un servicio de pedidos o de notificaciones). */
public record QuoteCreatedEvent(
        String eventId,
        String quoteId,
        Long productId,
        String productCode,
        Category category,
        int quantity,
        CustomerType customerType,
        BigDecimal unitPrice,
        BigDecimal total,
        String requestedBy,
        LocalDateTime occurredAt) {

    public static QuoteCreatedEvent of(Quote quote) {
        return new QuoteCreatedEvent(UUID.randomUUID().toString(), quote.id(), quote.productId(), quote.productCode(),
                quote.category(), quote.quantity(), quote.customerType(), quote.unitPrice(),
                quote.total(), quote.requestedBy(), quote.createdAt());
    }
}
