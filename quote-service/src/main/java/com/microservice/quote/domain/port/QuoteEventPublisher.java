package com.microservice.quote.domain.port;

import com.microservice.quote.domain.event.QuoteCreatedEvent;
import reactor.core.publisher.Mono;

/** Puerto de salida: registra el evento en el outbox, en la misma transacción que la cotización. */
public interface QuoteEventPublisher {

    Mono<Void> publish(QuoteCreatedEvent event);
}
