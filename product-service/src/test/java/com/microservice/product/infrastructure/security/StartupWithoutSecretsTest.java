package com.microservice.product.infrastructure.security;

import com.microservice.product.ProductServiceApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Garantiza que la aplicación no arranca sin secretos: no existen valores por defecto
 * para el secreto JWT ni para las contraseñas (nada sensible en el repositorio).
 */
class StartupWithoutSecretsTest {

    @Test
    void failsFastWhenJwtSecretAndPasswordsAreMissing() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(ProductServiceApplication.class)
                .properties("server.port=0",
                        "APP_JWT_SECRET=",
                        "APP_ADMIN_PASSWORD=",
                        "APP_VIEWER_PASSWORD=")
                .run()
                .close())
                .hasStackTraceContaining("app.security");
    }
}
