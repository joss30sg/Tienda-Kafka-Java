package com.microservice.product.infrastructure.security.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * @param accessToken JWT firmado
 * @param tokenType   siempre "Bearer"
 * @param expiresIn   segundos de vigencia
 */
@Schema(name = "TokenResponse", description = "Token JWT emitido")
public record TokenResponse(
        @Schema(description = "Token JWT firmado (HS256)", example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhZG1pbiJ9.firma")
        String accessToken,
        @Schema(description = "Tipo de token", example = "Bearer") String tokenType,
        @Schema(description = "Segundos de vigencia", example = "1800") long expiresIn) {
}
