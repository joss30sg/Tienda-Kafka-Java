package com.microservice.product.infrastructure.security.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Respuesta del login en formato OAuth2 (RFC 6749 §5.1): {@code access_token}, {@code token_type}, {@code expires_in}.
 * La usa el botón <b>Authorize</b> de Swagger UI (flujo "password") para obtener el token automáticamente.
 */
public record OAuth2TokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("token_type") String tokenType,
        @JsonProperty("expires_in") long expiresIn) {

    public static OAuth2TokenResponse from(TokenResponse token) {
        return new OAuth2TokenResponse(token.accessToken(), token.tokenType(), token.expiresIn());
    }
}
