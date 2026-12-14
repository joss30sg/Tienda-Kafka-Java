package com.microservice.product.domain.port;

import com.microservice.product.domain.event.ProductEvent;
import reactor.core.publisher.Mono;

/**
 * Puerto de salida para anunciar cambios de productos.
 *
 * <p>La implementación registra el evento en la tabla outbox dentro de la misma transacción
 * que el cambio del producto; un proceso aparte lo publica después en Kafka.</p>
 */
public interface ProductEventPublisher {

    Mono<Void> publish(ProductEvent event);
}
