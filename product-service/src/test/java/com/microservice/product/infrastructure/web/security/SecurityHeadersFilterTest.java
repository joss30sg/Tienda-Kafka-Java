package com.microservice.product.infrastructure.web.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SecurityHeadersFilterTest {

    @Mock
    private WebFilterChain chain;

    @Test
    void addsOwaspSecurityHeadersAndContinuesChain() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/products"));
        when(chain.filter(exchange)).thenReturn(Mono.empty());

        StepVerifier.create(new SecurityHeadersFilter().filter(exchange, chain)).verifyComplete();

        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(headers.getFirst("Content-Security-Policy")).contains("default-src 'none'");
        assertThat(headers.getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(headers.getFirst("Strict-Transport-Security")).startsWith("max-age=");
        verify(chain).filter(exchange);
    }

    @Test
    void usesStrictPolicyForApiAndRelaxedPolicyOnlyForSwaggerUi() {
        assertThat(SecurityHeadersFilter.contentSecurityPolicyFor("/api/v1/products"))
                .isEqualTo(SecurityHeadersFilter.API_CSP);
        assertThat(SecurityHeadersFilter.contentSecurityPolicyFor("/v3/api-docs"))
                .isEqualTo(SecurityHeadersFilter.API_CSP);
        assertThat(SecurityHeadersFilter.contentSecurityPolicyFor("/swagger-ui/index.html"))
                .isEqualTo(SecurityHeadersFilter.DOCS_CSP);
    }
}
