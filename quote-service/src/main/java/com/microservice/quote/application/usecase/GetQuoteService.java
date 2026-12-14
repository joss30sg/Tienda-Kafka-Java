package com.microservice.quote.application.usecase;

import com.microservice.quote.application.port.in.GetQuoteUseCase;
import com.microservice.quote.domain.exception.QuoteNotFoundException;
import com.microservice.quote.domain.model.Quote;
import com.microservice.quote.domain.port.QuoteRepositoryPort;
import reactor.core.publisher.Mono;

public class GetQuoteService implements GetQuoteUseCase {

    private final QuoteRepositoryPort quotes;

    public GetQuoteService(QuoteRepositoryPort quotes) {
        this.quotes = quotes;
    }

    @Override
    public Mono<Quote> execute(String id) {
        return quotes.findById(id).switchIfEmpty(Mono.error(() -> new QuoteNotFoundException(id)));
    }
}
