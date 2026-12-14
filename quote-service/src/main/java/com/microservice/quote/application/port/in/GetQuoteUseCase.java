package com.microservice.quote.application.port.in;

import com.microservice.quote.domain.model.Quote;
import reactor.core.publisher.Mono;

public interface GetQuoteUseCase {

    Mono<Quote> execute(String id);
}
