package com.microservice.product.application.dto;

/**
 * Petición de una página (base 0).
 *
 * @param page número de página, empezando en 0
 * @param size elementos por página
 */
public record PageQuery(int page, int size) {

    /** Posición del primer elemento de la página. */
    public long offset() {
        return (long) page * size;
    }
}
