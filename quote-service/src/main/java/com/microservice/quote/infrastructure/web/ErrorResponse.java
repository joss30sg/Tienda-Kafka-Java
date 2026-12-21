package com.microservice.quote.infrastructure.web;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Respuesta de error con el formato <b>RFC 9457 · Problem Details for HTTP APIs</b>
 * ({@code application/problem+json}), igual que en product-service.
 * Campos estándar: type, title, status, detail e instance. Extensiones: timestamp y errors.
 */
@Schema(name = "ErrorResponse", description = "Error con formato RFC 9457 (application/problem+json)")
public record ErrorResponse(
        @Schema(description = "Tipo de problema. 'about:blank' = el título es la frase HTTP estándar",
                example = "about:blank")
        String type,
        @Schema(description = "Título del estado HTTP", example = "Not Found") String title,
        @Schema(description = "Código HTTP", example = "404") int status,
        @Schema(description = "Mensaje seguro para el cliente",
                example = "El producto 'ELE-AUD-01' no está disponible para cotizar")
        String detail,
        @Schema(description = "Ruta que originó el error", example = "/api/v1/quotes") String instance,
        @Schema(description = "Momento del error (UTC)", example = "2026-12-14T10:00:00Z") Instant timestamp,
        @Schema(description = "Detalle por campo (solo en errores de validación)",
                example = "[\"quantity: debe ser mayor que o igual a 1\"]")
        List<String> errors) {

    public static final String DEFAULT_TYPE = "about:blank";
    private static final int MAX_PATH_LENGTH = 200;

    public ErrorResponse {
        errors = List.copyOf(errors);
    }

    public static ErrorResponse of(HttpStatus status, String detail, String path, List<String> errors) {
        return new ErrorResponse(DEFAULT_TYPE, status.getReasonPhrase(), status.value(), detail,
                sanitize(path), Instant.now(), errors);
    }

    /** Evita inyectar saltos de línea en logs o respuestas y acota la longitud de la ruta. */
    static String sanitize(String path) {
        return Optional.ofNullable(path)
                .map(text -> text.replaceAll("[\\r\\n\\t]", "_"))
                .map(text -> text.substring(0, Math.min(text.length(), MAX_PATH_LENGTH)))
                .orElse("");
    }
}
