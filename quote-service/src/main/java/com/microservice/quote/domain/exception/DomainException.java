package com.microservice.quote.domain.exception;

/** Error de negocio del servicio de cotizaciones. */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
