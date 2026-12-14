package com.microservice.product.infrastructure.web.dto;

import com.microservice.product.domain.model.Category;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(name = "ProductRequest", description = "Datos para crear o actualizar un producto de la tienda")
public record ProductRequest(
        @Schema(description = "Código único (se guarda en mayúsculas)", example = "ELE-AUD-01")
        @NotBlank(message = "es obligatorio")
        @Pattern(regexp = "^[A-Za-z0-9-]{3,30}$",
                message = "debe tener entre 3 y 30 caracteres alfanuméricos o guiones")
        String code,

        @Schema(description = "Nombre comercial del producto", example = "Audífonos inalámbricos")
        @NotBlank(message = "es obligatorio")
        @Size(max = 100, message = "no debe superar 100 caracteres")
        String name,

        @Schema(description = "Marca del producto", example = "Sonora")
        @NotBlank(message = "es obligatorio")
        @Size(max = 100, message = "no debe superar 100 caracteres")
        String brand,

        @Schema(description = "Categoría del producto", example = "ELECTRONICA")
        @NotNull(message = "es obligatorio (ELECTRONICA, ROPA, DEPORTES, HOGAR, JUGUETES, ALIMENTOS)")
        Category category,

        @Schema(description = "Descripción del producto (opcional)",
                example = "Bluetooth 5.3, 30 horas de batería")
        @Size(max = 255, message = "no debe superar 255 caracteres")
        String description,

        @Schema(description = "Precio unitario de venta", example = "149.90")
        @NotNull(message = "es obligatorio")
        @DecimalMin(value = "0.01", message = "debe ser mayor que cero")
        @Digits(integer = 10, fraction = 2, message = "máximo 10 enteros y 2 decimales")
        BigDecimal price,

        @Schema(description = "Unidades disponibles", example = "120")
        @NotNull(message = "es obligatorio")
        @Min(value = 0, message = "no puede ser negativo")
        @Max(value = 1_000_000, message = "no debe superar 1000000")
        Integer stock) {
}
