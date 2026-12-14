package com.microservice.product.application.dto;

import java.util.List;
import java.util.function.Function;

/**
 * Página de resultados, independiente de cualquier framework.
 *
 * @param content       elementos de la página
 * @param page          número de página (base 0)
 * @param size          tamaño de página solicitado
 * @param totalElements total de elementos en todas las páginas
 */
public record Page<T>(List<T> content, int page, int size, long totalElements) {

    public Page {
        content = List.copyOf(content);
    }

    public int totalPages() {
        return (int) ((totalElements + size - 1) / size);
    }

    /** Transforma el contenido conservando los datos de paginación. */
    public <R> Page<R> map(Function<T, R> mapper) {
        return new Page<>(content.stream().map(mapper).toList(), page, size, totalElements);
    }
}
