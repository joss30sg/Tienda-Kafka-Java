package com.microservice.product.domain.port;

import com.microservice.product.domain.model.Product;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Puerto de salida: el dominio define el contrato y la infraestructura lo implementa
 * (principio de inversión de dependencias).
 */
public interface ProductRepositoryPort {

    Mono<Product> save(Product product);

    /** Página de productos ordenada por nombre (sin distinguir mayúsculas) y luego por id, resuelta en la base. */
    Flux<Product> findPage(long offset, int limit);

    /** Todos los productos como flujo, en el mismo orden que la paginación (nombre y luego id). */
    Flux<Product> findAllOrdered();

    Mono<Long> count();

    Mono<Product> findById(Long id);

    Mono<Product> findByCode(String code);

    Mono<Boolean> existsByCode(String code);

    Mono<Void> deleteById(Long id);
}
