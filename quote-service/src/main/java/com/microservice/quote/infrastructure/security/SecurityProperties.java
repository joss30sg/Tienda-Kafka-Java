package com.microservice.quote.infrastructure.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Este servicio no emite tokens: valida los que emite product-service, con la misma clave HS256 y el mismo emisor.
 * Sin la clave (variable APP_JWT_SECRET) la aplicación no arranca.
 */
@Validated
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(@Valid @NotNull Jwt jwt) {

    public record Jwt(
            @NotBlank String issuer,
            @NotBlank @Size(min = 32, message = "debe tener al menos 32 caracteres para HS256") String secret) {
    }
}
