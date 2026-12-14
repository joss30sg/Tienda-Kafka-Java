package com.microservice.quote.infrastructure.web;

import com.microservice.quote.domain.exception.InvalidQuoteException;
import com.microservice.quote.domain.exception.ProductNotAvailableException;
import com.microservice.quote.domain.exception.QuoteNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebInputException;

import java.time.Instant;
import java.util.List;

/** Traduce los errores de negocio y de validación a respuestas JSON sin exponer detalles internos. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidQuoteException.class)
    ResponseEntity<ErrorResponse> invalidQuote(InvalidQuoteException error) {
        return response(HttpStatus.BAD_REQUEST, error.getMessage(), List.of());
    }

    @ExceptionHandler({ProductNotAvailableException.class, QuoteNotFoundException.class})
    ResponseEntity<ErrorResponse> notFound(RuntimeException error) {
        return response(HttpStatus.NOT_FOUND, error.getMessage(), List.of());
    }

    @ExceptionHandler(WebExchangeBindException.class)
    ResponseEntity<ErrorResponse> validation(WebExchangeBindException error) {
        List<String> details = error.getFieldErrors().stream()
                .map(field -> field.getField() + ": " + field.getDefaultMessage())
                .sorted()
                .toList();
        return response(HttpStatus.BAD_REQUEST, "Datos de la cotización inválidos", details);
    }

    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ErrorResponse> unreadable(ServerWebInputException error) {
        return response(HttpStatus.BAD_REQUEST, "El cuerpo de la solicitud no es válido", List.of());
    }

    private static ResponseEntity<ErrorResponse> response(HttpStatus status, String message, List<String> details) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, details));
    }
}
