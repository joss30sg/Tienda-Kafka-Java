package com.microservice.quote.infrastructure.web;

import com.microservice.quote.domain.model.CustomerType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record QuoteRequest(
        @Schema(description = "Código del producto a cotizar", example = "ELE-AUD-01") @NotBlank String productCode,
        @Schema(description = "Cantidad de unidades (1 a 1000)", example = "12") @NotNull @Min(1) @Max(1000) Integer quantity,
        @Schema(description = "Tipo de cliente: REGULAR, FRECUENTE o MAYORISTA", example = "FRECUENTE")
        @NotNull CustomerType customerType) {
}
