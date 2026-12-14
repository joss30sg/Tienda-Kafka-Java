package com.microservice.product.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "PageResponse", description = "Página de resultados")
public record PageResponse<T>(
        @Schema(description = "Elementos de la página") List<T> content,
        @Schema(description = "Número de página (empieza en 0)", example = "0") int page,
        @Schema(description = "Tamaño de página", example = "20") int size,
        @Schema(description = "Total de elementos", example = "1") long totalElements,
        @Schema(description = "Total de páginas", example = "1") int totalPages) {
}
