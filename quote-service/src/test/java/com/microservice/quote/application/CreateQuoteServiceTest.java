package com.microservice.quote.application;

import com.microservice.quote.application.dto.QuoteCommand;
import com.microservice.quote.application.usecase.CreateQuoteService;
import com.microservice.quote.application.usecase.GetQuoteService;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.exception.InvalidQuoteException;
import com.microservice.quote.domain.exception.ProductNotAvailableException;
import com.microservice.quote.domain.exception.QuoteNotFoundException;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import com.microservice.quote.domain.port.QuoteEventPublisher;
import com.microservice.quote.domain.port.QuoteRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CreateQuoteService · cotizar un producto del catálogo")
class CreateQuoteServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CatalogRepositoryPort catalog;
    @Mock
    private QuoteRepositoryPort quotes;
    @Mock
    private QuoteEventPublisher events;

    private CreateQuoteService service;

    @BeforeEach
    void setUp() {
        service = new CreateQuoteService(catalog, quotes, events, CLOCK);
    }

    private static CatalogProduct audifonos() {
        return new CatalogProduct(3L, "ELE-03", "Audífonos inalámbricos", "Sonora", Category.ELECTRONICA,
                new BigDecimal("100.00"), 40, 2L, true);
    }

    @Test
    void quotesSavesAndPublishesTheEvent() {
        when(catalog.findActiveByCode("ELE-03")).thenReturn(Mono.just(audifonos()));
        when(quotes.save(any(Quote.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(events.publish(any())).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new QuoteCommand(" ele-03 ", 12, CustomerType.FRECUENTE, "analista")))
                .assertNext(quote -> {
                    assertThat(quote.unitPrice()).isEqualByComparingTo("90.25");
                    assertThat(quote.total()).isEqualByComparingTo("1083.00");
                    assertThat(quote.listPrice()).isEqualByComparingTo("100.00");
                    assertThat(quote.requestedBy()).isEqualTo("analista");
                    assertThat(quote.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 14, 10, 0));
                    assertThat(quote.id()).isNotBlank();
                })
                .verifyComplete();

        ArgumentCaptor<QuoteCreatedEvent> event = ArgumentCaptor.forClass(QuoteCreatedEvent.class);
        verify(events).publish(event.capture());
        assertThat(event.getValue().productCode()).isEqualTo("ELE-03");
        assertThat(event.getValue().total()).isEqualByComparingTo("1083.00");
    }

    @Test
    void failsWhenTheProductIsNotInTheCatalog() {
        when(catalog.findActiveByCode("NO-EXISTE")).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new QuoteCommand("no-existe", 1, CustomerType.REGULAR, "analista")))
                .expectError(ProductNotAvailableException.class)
                .verify();

        verify(quotes, never()).save(any());
        verify(events, never()).publish(any());
    }

    @Test
    void aMissingProductCodeIsNotAvailable() {
        when(catalog.findActiveByCode("")).thenReturn(Mono.empty());

        StepVerifier.create(service.execute(new QuoteCommand(null, 1, CustomerType.REGULAR, "analista")))
                .expectError(ProductNotAvailableException.class)
                .verify();

        verify(quotes, never()).save(any());
    }

    @Test
    void rejectsQuantityAboveStockWithoutSaving() {
        when(catalog.findActiveByCode("ELE-03")).thenReturn(Mono.just(audifonos()));

        StepVerifier.create(service.execute(new QuoteCommand("ELE-03", 41, CustomerType.REGULAR, "analista")))
                .expectError(InvalidQuoteException.class)
                .verify();

        verify(quotes, never()).save(any());
    }

    @Test
    void getQuoteFailsWithNotFound() {
        when(quotes.findById("x")).thenReturn(Mono.empty());

        StepVerifier.create(new GetQuoteService(quotes).execute("x"))
                .expectError(QuoteNotFoundException.class)
                .verify();
    }
}
