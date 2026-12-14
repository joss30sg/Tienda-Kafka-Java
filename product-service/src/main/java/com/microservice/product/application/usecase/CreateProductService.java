package com.microservice.product.application.usecase;

import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.application.port.in.CreateProductUseCase;
import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDateTime;

/** Crea un producto y anuncia el evento CREATED (en la misma transacción, vía outbox). */
public class CreateProductService implements CreateProductUseCase {

    private final ProductRepositoryPort repository;
    private final ProductEventPublisher events;
    private final Clock clock;

    public CreateProductService(ProductRepositoryPort repository, ProductEventPublisher events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Mono<Product> execute(ProductCommand command) {
        return Mono.fromCallable(() -> Product.create(
                        command.code(), command.name(), command.brand(), command.category(),
                        command.description(), command.price(), command.stock(),
                        LocalDateTime.now(clock)))
                .flatMap(product -> repository.existsByCode(product.code())
                        .filter(Boolean.FALSE::equals)
                        .switchIfEmpty(Mono.error(() -> new DuplicateProductCodeException(product.code())))
                        .flatMap(codeAvailable -> repository.save(product)))
                .flatMap(saved -> events.publish(ProductEvent.created(saved, LocalDateTime.now(clock)))
                        .thenReturn(saved));
    }
}
