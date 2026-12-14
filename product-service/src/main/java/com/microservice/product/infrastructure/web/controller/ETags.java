package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.infrastructure.web.exception.InvalidIfMatchException;
import com.microservice.product.infrastructure.web.exception.PreconditionRequiredException;
import reactor.core.publisher.Mono;

/**
 * Concurrencia optimista sobre HTTP (RFC 9110): la versión del producto viaja como ETag
 * en las respuestas y el cliente la devuelve en la cabecera If-Match del PUT.
 */
final class ETags {

    private ETags() {
    }

    /** ETag fuerte a partir de la versión, p. ej. {@code "3"}. */
    static String of(Long version) {
        return "\"" + version + "\"";
    }

    /** Lee la versión de If-Match ({@code "3"}, {@code W/"3"} o {@code 3}). Si falta da 428 y si no es un número, 400. */
    static Mono<Long> expectedVersion(String ifMatch) {
        return Mono.justOrEmpty(ifMatch)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .switchIfEmpty(Mono.error(PreconditionRequiredException::new))
                .map(value -> value.replaceFirst("^W/", "").replace("\"", ""))
                .map(Long::valueOf)
                .onErrorMap(NumberFormatException.class, error -> new InvalidIfMatchException());
    }
}
