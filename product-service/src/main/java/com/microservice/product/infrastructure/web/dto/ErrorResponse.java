package com.microservice.product.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * Respuesta de error con el formato estándar <b>RFC 9457 · Problem Details for HTTP APIs</b>
 * ({@code application/problem+json}). Campos estándar: type, title, status, detail, instance.
 * Extensiones: timestamp y errors (detalle por campo en validaciones).
 */
@Schema(name = "ErrorResponse", description = "Error con formato RFC 9457 (application/problem+json)")
public record ErrorResponse(
        @Schema(description = "Tipo de problema (RFC 9457). 'about:blank' = el título es la frase HTTP estándar",
                example = "about:blank")
        String type,
        @Schema(description = "Título del estado HTTP", example = "Bad Request") String title,
        @Schema(description = "Código HTTP", example = "400") int status,
        @Schema(description = "Mensaje seguro para el cliente", example = "La petición contiene datos inválidos")
        String detail,
        @Schema(description = "Ruta que originó el error", example = "/api/v1/products") String instance,
        @Schema(description = "Momento del error (UTC)", example = "2026-11-28T16:16:15Z") Instant timestamp,
        @Schema(description = "Detalle por campo (solo en errores de validación)",
                example = "[\"stock: es obligatorio\", \"brand: es obligatorio\"]")
        List<String> errors) {

    public static final String DEFAULT_TYPE = "about:blank";
}
