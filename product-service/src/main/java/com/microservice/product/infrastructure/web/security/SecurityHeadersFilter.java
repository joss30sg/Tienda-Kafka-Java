package com.microservice.product.infrastructure.web.security;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * Cabeceras de seguridad recomendadas por OWASP Secure Headers Project para APIs REST.
 * Se aplican a todas las respuestas, incluidas las de error.
 * <p>
 * La API usa la CSP más estricta ({@code default-src 'none'}). Solo las páginas de Swagger UI
 * reciben una CSP que permite cargar sus propios scripts y estilos (mismo origen).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeadersFilter implements WebFilter {

    static final String CONTENT_SECURITY_POLICY = "Content-Security-Policy";
    static final String API_CSP = "default-src 'none'; frame-ancestors 'none'";
    static final String DOCS_CSP = "default-src 'self'; script-src 'self' 'unsafe-inline'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'";

    private static final List<String> DOCS_PREFIXES = List.of("/swagger-ui", "/webjars/swagger-ui");

    static final Map<String, String> SECURITY_HEADERS = Map.of(
            "X-Content-Type-Options", "nosniff",
            "X-Frame-Options", "DENY",
            "Referrer-Policy", "no-referrer",
            "Strict-Transport-Security", "max-age=31536000; includeSubDomains",
            "Permissions-Policy", "geolocation=(), camera=(), microphone=()",
            HttpHeaders.CACHE_CONTROL, "no-store");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        HttpHeaders headers = exchange.getResponse().getHeaders();
        SECURITY_HEADERS.forEach(headers::set);
        headers.set(CONTENT_SECURITY_POLICY, contentSecurityPolicyFor(exchange.getRequest().getPath().value()));
        return chain.filter(exchange);
    }

    static String contentSecurityPolicyFor(String path) {
        return DOCS_PREFIXES.stream()
                .filter(path::startsWith)
                .findFirst()
                .map(docsPrefix -> DOCS_CSP)
                .orElse(API_CSP);
    }
}
