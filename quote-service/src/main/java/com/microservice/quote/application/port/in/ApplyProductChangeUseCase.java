package com.microservice.quote.application.port.in;

import com.microservice.quote.application.dto.ProductChange;
import reactor.core.publisher.Mono;

public interface ApplyProductChangeUseCase {

    /** Devuelve {@code true} si el cambio se aplicó y {@code false} si se descartó por ser repetido o atrasado. */
    Mono<Boolean> execute(ProductChange change);
}
