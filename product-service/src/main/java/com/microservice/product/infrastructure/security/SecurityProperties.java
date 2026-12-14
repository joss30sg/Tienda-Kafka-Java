package com.microservice.product.infrastructure.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Configuración de seguridad tipada ({@code app.security.*}) validada al arrancar:
 * si falta el secreto o es demasiado corto, la aplicación no inicia.
 */
@Validated
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        @Valid @NotNull Jwt jwt,
        @NotEmpty List<@Valid UserAccount> users) {

    /**
     * @param issuer     emisor que se firma en el token y se exige al validarlo
     * @param secret     clave HMAC (HS256 requiere al menos 256 bits = 32 caracteres)
     * @param expiration vigencia del token
     */
    public record Jwt(
            @NotBlank String issuer,
            @NotBlank @Size(min = 32, message = "debe tener al menos 32 caracteres para HS256") String secret,
            @NotNull Duration expiration) {
    }

    public record UserAccount(
            @NotBlank String username,
            @NotBlank String password,
            @NotEmpty List<@NotBlank String> roles) {
    }
}
