package com.microservice.product.application.usecase;

import com.microservice.product.application.port.in.DeleteProductUseCase;
import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDateTime;

/** Elimina un producto y anuncia el evento DELETED (en la misma transacción, vía outbox). */
public class DeleteProductService implements DeleteProductUseCase {

    private final ProductRepositoryPort repository;
    private final ProductEventPublisher events;
    private final Clock clock;

    public DeleteProductService(ProductRepositoryPort repository, ProductEventPublisher events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Mono<Void> execute(Long id) {
        return repository.findById(id)
                .switchIfEmpty(Mono.error(() -> new ProductNotFoundException(id)))
                .flatMap(product -> repository.deleteById(product.id())
                        .then(events.publish(ProductEvent.deleted(product, LocalDateTime.now(clock)))));
    }
}
