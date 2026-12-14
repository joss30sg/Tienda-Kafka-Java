package com.microservice.product.infrastructure.web.error;

import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

/**
 * Red de seguridad global: cualquier error que no gestione un handler
 * (ruta inexistente, error en un filtro, etc.) responde con el mismo {@link ErrorResponse}.
 * Se registra antes que el manejador por defecto de Spring Boot (order -1).
 */
@Component
@Order(-2)
public class GlobalErrorWebExceptionHandler implements WebExceptionHandler {

    private final JsonErrorWriter errorWriter;

    public GlobalErrorWebExceptionHandler(JsonErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        return Mono.just(exchange.getResponse())
                .filter(response -> !response.isCommitted())
                .switchIfEmpty(Mono.error(error))
                .flatMap(response -> errorWriter.write(exchange, error));
    }
}
