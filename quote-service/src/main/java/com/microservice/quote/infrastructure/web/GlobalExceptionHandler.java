package com.microservice.quote.infrastructure.web;

import com.microservice.quote.domain.exception.DomainException;
import com.microservice.quote.domain.exception.InvalidQuoteException;
import com.microservice.quote.domain.exception.ProductNotAvailableException;
import com.microservice.quote.domain.exception.QuoteNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Traduce los errores a respuestas RFC 9457 sin exponer detalles internos.
 *
 * <p>Los errores de negocio se resuelven por su jerarquía: una {@link DomainException} nueva funciona sin tocar
 * esta clase (responde 422); solo hace falta registrarla aquí si necesita otro código HTTP.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String INVALID_REQUEST = "Datos de la cotización inválidos";
    static final String MALFORMED_BODY = "El cuerpo de la solicitud no es válido";
    static final String GENERIC_ERROR = "Ocurrió un error inesperado";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Map<Class<? extends DomainException>, HttpStatus> STATUS_BY_DOMAIN_ERROR = Map.of(
            InvalidQuoteException.class, HttpStatus.BAD_REQUEST,
            ProductNotAvailableException.class, HttpStatus.NOT_FOUND,
            QuoteNotFoundException.class, HttpStatus.NOT_FOUND);

    @ExceptionHandler(DomainException.class)
    ResponseEntity<ErrorResponse> domain(DomainException error, ServerWebExchange exchange) {
        return response(statusOf(error), error.getMessage(), exchange, List.of());
    }

    @ExceptionHandler(WebExchangeBindException.class)
    ResponseEntity<ErrorResponse> validation(WebExchangeBindException error, ServerWebExchange exchange) {
        List<String> details = error.getFieldErrors().stream()
                .map(field -> field.getField() + ": " + field.getDefaultMessage())
                .sorted()
                .toList();
        return response(HttpStatus.BAD_REQUEST, INVALID_REQUEST, exchange, details);
    }

    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ErrorResponse> unreadable(ServerWebInputException error, ServerWebExchange exchange) {
        return response(HttpStatus.BAD_REQUEST, MALFORMED_BODY, exchange, List.of());
    }

    /** Errores HTTP de Spring (ruta inexistente, método no permitido...): conserva su código. */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorResponse> httpError(ResponseStatusException error, ServerWebExchange exchange) {
        HttpStatus status = Optional.ofNullable(HttpStatus.resolve(error.getStatusCode().value()))
                .orElse(HttpStatus.INTERNAL_SERVER_ERROR);
        return response(status, status.getReasonPhrase(), exchange, List.of());
    }

    /** Cualquier otro error: se registra completo en el log y el cliente recibe un mensaje genérico. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception error, ServerWebExchange exchange) {
        log.error("{} {} -> 500", exchange.getRequest().getMethod(),
                ErrorResponse.sanitize(exchange.getRequest().getPath().value()), error);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_ERROR, exchange, List.of());
    }

    /** Busca el código de la clase más específica registrada, subiendo por la jerarquía; si no hay, 422. */
    static HttpStatus statusOf(DomainException error) {
        Class<?> type = error.getClass();
        while (DomainException.class.isAssignableFrom(type)) {
            HttpStatus status = STATUS_BY_DOMAIN_ERROR.get(type);
            if (status != null) {
                return status;
            }
            type = type.getSuperclass();
        }
        return HttpStatus.UNPROCESSABLE_ENTITY;
    }

    private static ResponseEntity<ErrorResponse> response(HttpStatus status, String detail,
                                                          ServerWebExchange exchange, List<String> errors) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ErrorResponse.of(status, detail, exchange.getRequest().getPath().value(), errors));
    }
}
