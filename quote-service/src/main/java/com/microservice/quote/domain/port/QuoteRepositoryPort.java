package com.microservice.quote.domain.port;

import com.microservice.quote.domain.model.Quote;
import reactor.core.publisher.Mono;

public interface QuoteRepositoryPort {

    Mono<Quote> save(Quote quote);

    Mono<Quote> findById(String id);
}
