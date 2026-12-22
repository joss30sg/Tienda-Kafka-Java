package com.microservice.quote.infrastructure.messaging;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Configuración de mensajería (prefijo {@code app.messaging}).
 *
 * @param productsTopic    eventos de productos que se consumen
 * @param productsDltTopic mensajes que no se pudieron procesar tras los reintentos (dead letter topic)
 * @param quotesTopic      cotizaciones creadas que este servicio publica
 */
@Validated
@ConfigurationProperties(prefix = "app.messaging")
public record MessagingProperties(
        @NotBlank String productsTopic,
        @NotBlank String productsDltTopic,
        @NotBlank String quotesTopic,
        @Min(1) int partitions,
        @Valid @NotNull Retry retry,
        @Valid @NotNull Relay relay) {

    /** Reintentos ante errores transitorios antes de enviar el mensaje al DLT. */
    public record Retry(@Min(0) long intervalMs, @Min(0) long maxAttempts) {
    }

    public record Relay(boolean enabled, @Min(1) int batchSize, @NotNull Duration retention) {
    }
}
