package com.microservice.product.infrastructure.web.dto;

import com.microservice.product.domain.model.Category;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(name = "ProductResponse", description = "Producto de la tienda")
public record ProductResponse(
        @Schema(description = "Identificador", example = "1") Long id,
        @Schema(description = "Código único", example = "ELE-AUD-01") String code,
        @Schema(description = "Nombre comercial", example = "Audífonos inalámbricos") String name,
        @Schema(description = "Marca", example = "Sonora") String brand,
        @Schema(description = "Categoría", example = "ELECTRONICA") Category category,
        @Schema(description = "Descripción", example = "Bluetooth 5.3, 30 horas de batería")
        String description,
        @Schema(description = "Precio unitario", example = "149.90") BigDecimal price,
        @Schema(description = "Unidades disponibles", example = "120") Integer stock,
        @Schema(description = "Fecha de creación (UTC)", example = "2026-11-28T16:16:14") LocalDateTime createdAt,
        @Schema(description = "Fecha de última actualización (UTC)", example = "2026-11-28T16:16:14")
        LocalDateTime updatedAt,
        @Schema(description = "Versión para concurrencia optimista: envíala en la cabecera If-Match del PUT",
                example = "0")
        Long version) {
}
