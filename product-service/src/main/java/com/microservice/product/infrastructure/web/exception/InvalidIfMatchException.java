package com.microservice.product.infrastructure.web.exception;

/** 400: la cabecera If-Match no contiene una versión numérica válida. */
public class InvalidIfMatchException extends RuntimeException {

    public InvalidIfMatchException() {
        super("La cabecera If-Match debe contener la versión numérica del producto, p. ej. If-Match: \"0\"");
    }
}
