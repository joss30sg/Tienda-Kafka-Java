package com.microservice.product.infrastructure.persistence;

import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Adaptador de salida: implementa el puerto del dominio usando Spring Data R2DBC.
 */
@Component
public class ProductRepositoryAdapter implements ProductRepositoryPort {

    private final ProductR2dbcRepository repository;

    public ProductRepositoryAdapter(ProductR2dbcRepository repository) {
        this.repository = repository;
    }

    @Override
    public Mono<Product> save(Product product) {
        return Mono.just(product)
                .map(ProductPersistenceMapper::toEntity)
                .flatMap(repository::save)
                .map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Product> findPage(long offset, int limit) {
        return repository.findPage(offset, limit).map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Flux<Product> findAllOrdered() {
        return repository.findAllOrdered().map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Long> count() {
        return repository.count();
    }

    @Override
    public Mono<Product> findById(Long id) {
        return repository.findById(id).map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Product> findByCode(String code) {
        return repository.findByCode(code).map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Mono<Boolean> existsByCode(String code) {
        return repository.existsByCode(code);
    }

    @Override
    public Mono<Void> deleteById(Long id) {
        return repository.deleteById(id);
    }
}
