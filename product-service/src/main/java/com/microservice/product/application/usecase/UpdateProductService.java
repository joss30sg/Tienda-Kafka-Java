package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.application.port.in.UpdateProductUseCase;
import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.exception.ProductVersionConflictException;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Actualiza un producto con control de concurrencia optimista:
 * <ol>
 *   <li>el producto debe existir (404);</li>
 *   <li>la versión enviada por el cliente debe ser la actual (412), así nadie pisa cambios ajenos;</li>
 *   <li>el nuevo código no puede pertenecer a otro producto (409);</li>
 *   <li>al guardar, la base vuelve a comprobar la versión ({@code @Version}) para cubrir carreras;</li>
 *   <li>se anuncia el evento UPDATED con la nueva versión.</li>
 * </ol>
 */
public class UpdateProductService implements UpdateProductUseCase {

    private final ProductRepositoryPort repository;
    private final ProductEventPublisher events;
    private final Clock clock;

    public UpdateProductService(ProductRepositoryPort repository, ProductEventPublisher events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Mono<Product> execute(Long id, long expectedVersion, ProductCommand command) {
        return repository.findById(id)
                .switchIfEmpty(Mono.error(() -> new ProductNotFoundException(id)))
                .filter(existing -> existing.hasVersion(expectedVersion))
                .switchIfEmpty(Mono.error(() -> new ProductVersionConflictException(id, expectedVersion)))
                .map(existing -> existing.update(
                        command.code(), command.name(), command.brand(), command.category(),
                        command.description(), command.price(), command.stock(),
                        LocalDateTime.now(clock)))
                .flatMap(updated -> ensureCodeAvailable(updated.code(), id).thenReturn(updated))
                .flatMap(repository::save)
                .flatMap(saved -> events.publish(ProductEvent.updated(saved, LocalDateTime.now(clock)))
                        .thenReturn(saved));
    }

    /** Falla si el código ya pertenece a otro producto distinto del que se actualiza. */
    private Mono<Void> ensureCodeAvailable(String code, Long id) {
        return repository.findByCode(code)
                .filter(other -> !other.id().equals(id))
                .flatMap(other -> Mono.<Product>error(new DuplicateProductCodeException(code)))
                .then();
    }
}
