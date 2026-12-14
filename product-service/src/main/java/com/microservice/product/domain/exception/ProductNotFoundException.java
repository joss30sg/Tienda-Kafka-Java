package com.microservice.product.domain.exception;

public class ProductNotFoundException extends DomainException {

    public ProductNotFoundException(Long id) {
        super("No existe un producto con id " + id);
    }
}
