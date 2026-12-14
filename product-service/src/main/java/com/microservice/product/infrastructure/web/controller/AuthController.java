package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.infrastructure.security.JwtTokenService;
import com.microservice.product.infrastructure.security.dto.OAuth2TokenResponse;
import com.microservice.product.infrastructure.security.dto.TokenRequest;
import com.microservice.product.infrastructure.security.dto.TokenResponse;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Login: recibe usuario y contraseña y devuelve un JWT. Acepta JSON (Postman, cURL) y formulario
 * (el botón Authorize de Swagger). Con credenciales incorrectas responde 401 sin decir si el usuario existe.
 * Está oculto en Swagger para que la contraseña no se escriba en un campo de texto visible.
 */
@Hidden
@RestController
@RequestMapping(path = AuthController.BASE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
public class AuthController {

    public static final String BASE_PATH = "/api/v1/auth";
    public static final String TOKEN_PATH = BASE_PATH + "/token";
    static final String PASSWORD_GRANT = "password";

    private final ReactiveAuthenticationManager authenticationManager;
    private final JwtTokenService tokenService;

    public AuthController(ReactiveAuthenticationManager credentialsAuthenticationManager,
                          JwtTokenService tokenService) {
        this.authenticationManager = credentialsAuthenticationManager;
        this.tokenService = tokenService;
    }

    @PostMapping(path = "/token", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<TokenResponse> token(@Valid @RequestBody Mono<TokenRequest> request) {
        return request
                .map(body -> UsernamePasswordAuthenticationToken.unauthenticated(body.username(), body.password()))
                .flatMap(authenticationManager::authenticate)
                .flatMap(tokenService::issue);
    }

    /** Login en formato formulario (flujo OAuth2 "password"), el que usa Authorize en Swagger. */
    @PostMapping(path = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Mono<OAuth2TokenResponse> tokenForm(ServerWebExchange exchange) {
        return exchange.getFormData()
                .map(AuthController::toCredentials)
                .flatMap(authenticationManager::authenticate)
                .flatMap(tokenService::issue)
                .map(OAuth2TokenResponse::from);
    }

    private static UsernamePasswordAuthenticationToken toCredentials(MultiValueMap<String, String> form) {
        Optional.ofNullable(form.getFirst("grant_type"))
                .filter(PASSWORD_GRANT::equals)
                .orElseThrow(() -> new ServerWebInputException("grant_type debe ser 'password'"));
        return UsernamePasswordAuthenticationToken.unauthenticated(
                requiredField(form, "username"), requiredField(form, "password"));
    }

    private static String requiredField(MultiValueMap<String, String> form, String name) {
        return Optional.ofNullable(form.getFirst(name))
                .filter(StringUtils::hasText)
                .orElseThrow(() -> new ServerWebInputException("Falta el campo " + name));
    }
}
