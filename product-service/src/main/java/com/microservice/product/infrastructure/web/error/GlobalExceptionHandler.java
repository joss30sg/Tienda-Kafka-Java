package com.microservice.product.infrastructure.web.error;

import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Manejo de errores reactivo y centralizado para todos los controllers ({@code @RestControllerAdvice}).
 * Cualquier error emitido por un {@code Mono}/{@code Flux} de un endpoint llega aquí y se
 * transforma en un {@link ErrorResponse} RFC 9457 ({@code application/problem+json}).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private final ErrorResponseFactory errorFactory;

    public GlobalExceptionHandler(ErrorResponseFactory errorFactory) {
        this.errorFactory = errorFactory;
    }

    @ExceptionHandler(Throwable.class)
    public Mono<ResponseEntity<ErrorResponse>> handle(Throwable error, ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        return Mono.fromSupplier(() -> errorFactory.create(error, request.getMethod().name(), request.getPath().value()))
                .map(body -> ResponseEntity.status(body.status())
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(body));
    }
}
