package com.microservice.quote.domain.exception;

/** El producto no existe en el catálogo local o fue eliminado (404). */
public class ProductNotAvailableException extends DomainException {

    public ProductNotAvailableException(String code) {
        super("El producto '" + code + "' no está disponible para cotizar");
    }
}
