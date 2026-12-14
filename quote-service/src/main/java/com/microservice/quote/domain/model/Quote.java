package com.microservice.quote.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Cotización de una compra: precio unitario con descuentos y total por la cantidad pedida.
 *
 * @param listPrice precio de lista del producto al momento de cotizar
 * @param unitPrice precio unitario después de aplicar los descuentos
 * @param total     unitPrice × quantity
 */
public record Quote(
        String id,
        Long productId,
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
}
