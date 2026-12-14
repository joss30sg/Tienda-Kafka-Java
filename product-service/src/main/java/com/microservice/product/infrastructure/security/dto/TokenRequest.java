package com.microservice.product.infrastructure.security.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "TokenRequest", description = "Credenciales para obtener un token")
public record TokenRequest(
        @Schema(description = "Usuario (admin = rol ADMIN, consulta = rol USER)", example = "admin")
        @NotBlank(message = "es obligatorio")
        @Size(max = 100, message = "no debe superar 100 caracteres")
        String username,

        @Schema(description = "Contraseña definida en APP_ADMIN_PASSWORD / APP_VIEWER_PASSWORD",
                format = "password")
        @NotBlank(message = "es obligatorio")
        @Size(max = 128, message = "no debe superar 128 caracteres")
        String password) {

    /** Evita que la contraseña aparezca en logs si el objeto se imprime. */
    @Override
    public String toString() {
        return "TokenRequest[username=" + username + ", password=****]";
    }
}
