package com.microservice.product.domain.exception;

public class InvalidProductException extends DomainException {

    public InvalidProductException(String message) {
        super(message);
    }
}
