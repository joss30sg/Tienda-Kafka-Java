package com.microservice.product.infrastructure.persistence;

import com.microservice.product.domain.model.Category;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Modelo de persistencia (tabla PRODUCTS). Se mantiene separado del modelo de dominio
 * para que el dominio no dependa de anotaciones de Spring Data.
 * <p>
 * {@code @Version}: Spring Data R2DBC hace {@code UPDATE ... WHERE id = ? AND version = ?} e incrementa la versión;
 * si otra operación la cambió antes, lanza {@code OptimisticLockingFailureException} (bloqueo optimista).
 */
@Table("products")
public record ProductEntity(
        @Id Long id,
        @Column("code") String code,
        @Column("name") String name,
        @Column("brand") String brand,
        @Column("category") Category category,
        @Column("description") String description,
        @Column("price") BigDecimal price,
        @Column("stock") Integer stock,
        @Column("created_at") LocalDateTime createdAt,
        @Column("updated_at") LocalDateTime updatedAt,
        @Version @Column("version") Long version) {
}
