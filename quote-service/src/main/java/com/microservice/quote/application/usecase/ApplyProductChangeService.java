package com.microservice.quote.application.usecase;

import com.microservice.quote.application.dto.ProductChange;
import com.microservice.quote.application.port.in.ApplyProductChangeUseCase;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import reactor.core.publisher.Mono;

/**
 * Mantiene el catálogo local con los eventos de productos.
 *
 * <p>Kafka entrega "al menos una vez" y un reinicio puede repetir mensajes: el cambio solo se aplica si su versión
 * es mayor que la guardada. Así procesar dos veces el mismo evento, o uno atrasado, no altera el catálogo.
 * Una eliminación deja el producto inactivo (con su versión), para que un evento anterior no lo reviva.</p>
 */
public class ApplyProductChangeService implements ApplyProductChangeUseCase {

    private final CatalogRepositoryPort catalog;

    public ApplyProductChangeService(CatalogRepositoryPort catalog) {
        this.catalog = catalog;
    }

    @Override
    public Mono<Boolean> execute(ProductChange change) {
        return catalog.findById(change.productId())
                .map(existing -> existing.isOlderThan(change.version()))
                .defaultIfEmpty(true)
                .flatMap(isNewer -> isNewer
                        ? catalog.save(toCatalogProduct(change)).thenReturn(true)
                        : Mono.just(false));
    }

    private static CatalogProduct toCatalogProduct(ProductChange change) {
        return new CatalogProduct(change.productId(), change.code(), change.name(), change.brand(),
                change.category(), change.price(), change.stock() == null ? 0 : change.stock(), change.version(),
                change.type() != ProductChange.ChangeType.DELETED);
    }
}
