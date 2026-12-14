package com.microservice.quote.domain.model;

import java.math.BigDecimal;

/**
 * Copia local de un producto de la tienda, construida a partir de los eventos de product-service.
 * El servicio de cotizaciones no consulta a product-service en cada pedido: usa esta copia (consistencia eventual).
 *
 * @param price   precio de lista
 * @param stock   unidades disponibles según el último evento recibido
 * @param version última versión aplicada; un evento con versión menor o igual se descarta (idempotencia)
 * @param active  {@code false} cuando el producto fue eliminado: ya no se puede cotizar
 */
public record CatalogProduct(
        Long productId,
        String code,
        String name,
        String brand,
        Category category,
        BigDecimal price,
        int stock,
        long version,
        boolean active) {

    /** El evento recibido es más nuevo que lo que ya se conoce. */
    public boolean isOlderThan(long incomingVersion) {
        return version < incomingVersion;
    }
}
