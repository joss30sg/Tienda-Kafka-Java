package com.microservice.product.domain.exception;

/**
 * El cliente intentó modificar una versión del producto que ya no es la actual
 * (otra operación lo cambió antes): se evita la "actualización perdida".
 */
public class ProductVersionConflictException extends DomainException {

    public ProductVersionConflictException(Long id, long expectedVersion) {
        super("El producto " + id + " fue modificado por otra operación (versión enviada: " + expectedVersion
                + "). Consulte la versión actual y vuelva a intentarlo");
    }
}
