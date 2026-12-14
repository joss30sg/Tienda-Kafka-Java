package com.microservice.quote.application.usecase;

import com.microservice.quote.application.dto.QuoteCommand;
import com.microservice.quote.application.port.in.CreateQuoteUseCase;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.exception.ProductNotAvailableException;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.PriceCalculator;
import com.microservice.quote.domain.model.Quote;
import com.microservice.quote.domain.port.CatalogRepositoryPort;
import com.microservice.quote.domain.port.QuoteEventPublisher;
import com.microservice.quote.domain.port.QuoteRepositoryPort;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

/** Cotiza una compra de un producto activo del catálogo, guarda la cotización y anuncia el evento (vía outbox). */
public class CreateQuoteService implements CreateQuoteUseCase {

    private final CatalogRepositoryPort catalog;
    private final QuoteRepositoryPort quotes;
    private final QuoteEventPublisher events;
    private final Clock clock;

    public CreateQuoteService(CatalogRepositoryPort catalog, QuoteRepositoryPort quotes,
                              QuoteEventPublisher events, Clock clock) {
        this.catalog = catalog;
        this.quotes = quotes;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Mono<Quote> execute(QuoteCommand command) {
        String code = command.productCode() == null ? "" : command.productCode().trim().toUpperCase(Locale.ROOT);
        return catalog.findActiveByCode(code)
                .switchIfEmpty(Mono.error(() -> new ProductNotAvailableException(code)))
                .map(product -> quoteFor(product, command))
                .flatMap(quotes::save)
                .flatMap(saved -> events.publish(QuoteCreatedEvent.of(saved)).thenReturn(saved));
    }

    private Quote quoteFor(CatalogProduct product, QuoteCommand command) {
        BigDecimal unitPrice = PriceCalculator.unitPrice(product, command.quantity(), command.customerType());
        return new Quote(UUID.randomUUID().toString(), product.productId(), product.code(), product.name(),
                product.brand(), product.category(), command.quantity(), command.customerType(), product.price(),
                unitPrice, PriceCalculator.total(unitPrice, command.quantity()),
                command.requestedBy(), LocalDateTime.now(clock));
    }
}
