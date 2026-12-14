package com.microservice.product.infrastructure.web.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.net.URI;

/**
 * Al abrir la raíz del servicio en el navegador (http://localhost:8080/) redirige a Swagger UI.
 * Si la documentación está desactivada (APP_DOCS_ENABLED=false), el destino responde 404.
 */
@Hidden
@RestController
public class HomeController {

    public static final String ROOT_PATH = "/";
    static final URI SWAGGER_UI = URI.create("/swagger-ui.html");

    @GetMapping(ROOT_PATH)
    public Mono<ResponseEntity<Void>> home() {
        return Mono.just(ResponseEntity.status(HttpStatus.FOUND).location(SWAGGER_UI).build());
    }
}
