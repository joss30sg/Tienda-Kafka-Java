package com.microservice.quote.infrastructure.messaging;

/** El evento recibido no tiene los datos mínimos: no tiene sentido reintentarlo (va al DLT). */
public class InvalidProductEventException extends RuntimeException {

    public InvalidProductEventException(String message) {
        super(message);
    }
}
