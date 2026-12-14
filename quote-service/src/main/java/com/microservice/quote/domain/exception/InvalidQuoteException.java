package com.microservice.quote.domain.exception;

/** Datos de la cotización fuera de las reglas de negocio (400). */
public class InvalidQuoteException extends DomainException {

    public InvalidQuoteException(String message) {
        super(message);
    }
}
