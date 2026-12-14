package com.microservice.product.infrastructure.config;

import com.microservice.product.application.port.in.CreateProductUseCase;
import com.microservice.product.application.port.in.DeleteProductUseCase;
import com.microservice.product.application.port.in.GetProductUseCase;
import com.microservice.product.application.port.in.ListAllProductsUseCase;
import com.microservice.product.application.port.in.ListProductsUseCase;
import com.microservice.product.application.port.in.UpdateProductUseCase;
import com.microservice.product.application.usecase.CreateProductService;
import com.microservice.product.application.usecase.DeleteProductService;
import com.microservice.product.application.usecase.GetProductService;
import com.microservice.product.application.usecase.ListAllProductsService;
import com.microservice.product.application.usecase.ListProductsService;
import com.microservice.product.application.usecase.UpdateProductService;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;

import java.time.Clock;

/**
 * Registra los casos de uso como beans. Así la capa de aplicación queda libre
 * de anotaciones de Spring y depende solo de abstracciones (puertos).
 *
 * <p>Los casos de uso que escriben se ejecutan en una transacción R2DBC: el cambio del producto y
 * su evento en la tabla outbox se guardan juntos o no se guarda ninguno.</p>
 */
@Configuration
public class BeanConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public TransactionalOperator transactionalOperator(ReactiveTransactionManager transactionManager) {
        return TransactionalOperator.create(transactionManager);
    }

    @Bean
    public CreateProductUseCase createProductUseCase(ProductRepositoryPort repository, ProductEventPublisher events,
                                                     Clock clock, TransactionalOperator transaction) {
        CreateProductService service = new CreateProductService(repository, events, clock);
        return command -> transaction.transactional(service.execute(command));
    }

    @Bean
    public ListProductsUseCase listProductsUseCase(ProductRepositoryPort repository) {
        return new ListProductsService(repository);
    }

    @Bean
    public ListAllProductsUseCase listAllProductsUseCase(ProductRepositoryPort repository) {
        return new ListAllProductsService(repository);
    }

    @Bean
    public GetProductUseCase getProductUseCase(ProductRepositoryPort repository) {
        return new GetProductService(repository);
    }

    @Bean
    public UpdateProductUseCase updateProductUseCase(ProductRepositoryPort repository, ProductEventPublisher events,
                                                     Clock clock, TransactionalOperator transaction) {
        UpdateProductService service = new UpdateProductService(repository, events, clock);
        return (id, expectedVersion, command) -> transaction.transactional(service.execute(id, expectedVersion, command));
    }

    @Bean
    public DeleteProductUseCase deleteProductUseCase(ProductRepositoryPort repository, ProductEventPublisher events,
                                                     Clock clock, TransactionalOperator transaction) {
        DeleteProductService service = new DeleteProductService(repository, events, clock);
        return id -> transaction.transactional(service.execute(id));
    }
}
