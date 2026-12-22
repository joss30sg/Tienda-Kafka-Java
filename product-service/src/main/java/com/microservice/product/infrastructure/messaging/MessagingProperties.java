package com.microservice.product.infrastructure.messaging;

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
 * @param productsTopic tópico donde se publican los eventos de productos
 * @param partitions    particiones del tópico (la clave es el id del producto: orden garantizado por producto)
 * @param relay         envío de la tabla outbox a Kafka
 */
@Validated
@ConfigurationProperties(prefix = "app.messaging")
public record MessagingProperties(
        @NotBlank String productsTopic,
        @Min(1) int partitions,
        @Valid @NotNull Relay relay) {

    /**
     * @param enabled    activa el envío periódico (se apaga en pruebas que no levantan Kafka)
     * @param batchSize  eventos pendientes que se envían en cada pasada
     */
    public record Relay(boolean enabled, @Min(1) int batchSize, @NotNull Duration retention) {
    }
}
