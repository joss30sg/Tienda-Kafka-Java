package com.microservice.quote.application.port.in;

import com.microservice.quote.application.dto.QuoteCommand;
import com.microservice.quote.domain.model.Quote;
import reactor.core.publisher.Mono;

public interface CreateQuoteUseCase {

    Mono<Quote> execute(QuoteCommand command);
}
