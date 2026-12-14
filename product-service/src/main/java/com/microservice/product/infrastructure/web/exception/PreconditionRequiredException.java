package com.microservice.product.infrastructure.web.exception;

/** 428: el PUT exige la cabecera If-Match con la versión que el cliente leyó (RFC 6585). */
public class PreconditionRequiredException extends RuntimeException {

    public PreconditionRequiredException() {
        super("La cabecera If-Match es obligatoria: envíe la versión del producto que consultó, p. ej. If-Match: \"0\"");
    }
}
