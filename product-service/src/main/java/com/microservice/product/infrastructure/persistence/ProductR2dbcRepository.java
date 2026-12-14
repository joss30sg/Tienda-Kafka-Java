package com.microservice.product.infrastructure.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ProductR2dbcRepository extends ReactiveCrudRepository<ProductEntity, Long> {

    /** Orden estable (nombre sin distinguir mayúsculas, luego id) y paginación resueltos en la base. */
    @Query("SELECT * FROM products ORDER BY LOWER(name), id LIMIT :limit OFFSET :offset")
    Flux<ProductEntity> findPage(long offset, int limit);

    /** Todos los productos con el mismo orden que la paginación; las filas se emiten a medida que llegan. */
    @Query("SELECT * FROM products ORDER BY LOWER(name), id")
    Flux<ProductEntity> findAllOrdered();

    Mono<ProductEntity> findByCode(String code);

    Mono<Boolean> existsByCode(String code);
}
