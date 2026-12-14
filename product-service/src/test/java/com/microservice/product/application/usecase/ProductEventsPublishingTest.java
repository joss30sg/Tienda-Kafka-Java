package com.microservice.product.application.usecase;

import com.microservice.product.domain.event.ProductEvent;
import com.microservice.product.domain.event.ProductEventType;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.model.Product;
import com.microservice.product.domain.port.ProductEventPublisher;
import com.microservice.product.domain.port.ProductRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.NOW;
import static com.microservice.product.ProductFixtures.command;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Eventos de productos · cada cambio anuncia su evento con la versión correcta")
class ProductEventsPublishingTest {

    @Mock
    private ProductRepositoryPort repository;

    @Mock
    private ProductEventPublisher events;

    private ProductEvent publishedEvent() {
        ArgumentCaptor<ProductEvent> captor = ArgumentCaptor.forClass(ProductEvent.class);
        verify(events).publish(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("crear publica CREATED con los datos guardados")
    void createPublishesCreated() {
        when(repository.existsByCode(anyString())).thenReturn(Mono.just(false));
        when(repository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            return Mono.just(new Product(10L, p.code(), p.name(), p.brand(), p.category(), p.description(),
                    p.price(), p.stock(), p.createdAt(), p.updatedAt(), 0L));
        });
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(new CreateProductService(repository, events, FIXED_CLOCK).execute(command("ele-10")))
                .assertNext(saved -> assertThat(saved.id()).isEqualTo(10L))
                .verifyComplete();

        ProductEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(ProductEventType.CREATED);
        assertThat(event.productId()).isEqualTo(10L);
        assertThat(event.code()).isEqualTo("ELE-10");
        assertThat(event.version()).isZero();
        assertThat(event.occurredAt()).isEqualTo(NOW);
        assertThat(event.eventId()).isNotBlank();
    }

    @Test
    @DisplayName("si el código ya existe no se guarda ni se publica nada")
    void duplicateCodeDoesNotPublish() {
        when(repository.existsByCode(anyString())).thenReturn(Mono.just(true));

        StepVerifier.create(new CreateProductService(repository, events, FIXED_CLOCK).execute(command("ELE-01")))
                .expectError(DuplicateProductCodeException.class)
                .verify();

        verify(events, never()).publish(any());
    }

    @Test
    @DisplayName("actualizar publica UPDATED con la nueva versión")
    void updatePublishesUpdated() {
        when(repository.findById(5L)).thenReturn(Mono.just(product(5L, "ELE-05", "Audífonos", 3L)));
        when(repository.findByCode(anyString())).thenReturn(Mono.empty());
        when(repository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            return Mono.just(new Product(p.id(), p.code(), p.name(), p.brand(), p.category(), p.description(),
                    p.price(), p.stock(), p.createdAt(), p.updatedAt(), 4L));
        });
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(new UpdateProductService(repository, events, FIXED_CLOCK).execute(5L, 3L, command("ELE-05")))
                .expectNextCount(1)
                .verifyComplete();

        ProductEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(ProductEventType.UPDATED);
        assertThat(event.version()).isEqualTo(4L);
    }

    @Test
    @DisplayName("eliminar publica DELETED con una versión mayor a la última conocida")
    void deletePublishesDeletedWithNextVersion() {
        when(repository.findById(8L)).thenReturn(Mono.just(product(8L, "ELE-08", "Audífonos", 2L)));
        when(repository.deleteById(8L)).thenReturn(Mono.empty());
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(new DeleteProductService(repository, events, FIXED_CLOCK).execute(8L)).verifyComplete();

        ProductEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(ProductEventType.DELETED);
        assertThat(event.productId()).isEqualTo(8L);
        assertThat(event.version()).isEqualTo(3L);
    }

    @Test
    @DisplayName("si falla el registro del evento, la operación falla (y la transacción se revierte)")
    void publishFailurePropagates() {
        when(repository.findById(8L)).thenReturn(Mono.just(product(8L, "ELE-08", "Audífonos", 2L)));
        when(repository.deleteById(8L)).thenReturn(Mono.empty());
        when(events.publish(any())).thenReturn(Mono.error(new IllegalStateException("outbox no disponible")));

        StepVerifier.create(new DeleteProductService(repository, events, FIXED_CLOCK).execute(8L))
                .expectErrorMessage("outbox no disponible")
                .verify();
    }
}
