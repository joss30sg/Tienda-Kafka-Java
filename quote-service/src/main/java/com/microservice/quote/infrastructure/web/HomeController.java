package com.microservice.quote.infrastructure.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.net.URI;

/** Al abrir el servicio en el navegador redirige a Swagger UI. */
@RestController
public class HomeController {

    @GetMapping("/")
    public Mono<ResponseEntity<Void>> home() {
        return Mono.just(ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/swagger-ui.html")).build());
    }
}
