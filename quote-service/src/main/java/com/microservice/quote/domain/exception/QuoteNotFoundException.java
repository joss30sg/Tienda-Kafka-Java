package com.microservice.quote.domain.exception;

/** Cotización inexistente (404). */
public class QuoteNotFoundException extends DomainException {

    public QuoteNotFoundException(String id) {
        super("No existe la cotización " + id);
    }
}
