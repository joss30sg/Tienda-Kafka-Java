package com.microservice.product.infrastructure.web.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * Escribe un {@link ErrorResponse} (RFC 9457) directamente en el exchange.
 * Lo comparten el manejador global y Spring Security (401/403), así todas
 * las respuestas de error tienen el mismo formato.
 */
@Component
public class JsonErrorWriter {

    /** Cabeceras que exige el estándar HTTP en algunos estados: un 401 debe llevar WWW-Authenticate. */
    private static final Map<Integer, Map<String, String>> HEADERS_BY_STATUS = Map.of(
            HttpStatus.UNAUTHORIZED.value(), Map.of(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));

    private final ErrorResponseFactory errorFactory;
    private final ObjectMapper objectMapper;

    public JsonErrorWriter(ErrorResponseFactory errorFactory, ObjectMapper objectMapper) {
        this.errorFactory = errorFactory;
        this.objectMapper = objectMapper;
    }

    public Mono<Void> write(ServerWebExchange exchange, Throwable error) {
        ServerHttpRequest request = exchange.getRequest();
        ServerHttpResponse response = exchange.getResponse();
        ErrorResponse body = errorFactory.create(error, request.getMethod().name(), request.getPath().value());

        response.setStatusCode(HttpStatus.valueOf(body.status()));
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        HEADERS_BY_STATUS.getOrDefault(body.status(), Map.of()).forEach(response.getHeaders()::set);

        return Mono.fromCallable(() -> objectMapper.writeValueAsBytes(body))
                .map(bytes -> response.bufferFactory().wrap(bytes))
                .flatMap(buffer -> response.writeWith(Mono.just(buffer)));
    }
}
