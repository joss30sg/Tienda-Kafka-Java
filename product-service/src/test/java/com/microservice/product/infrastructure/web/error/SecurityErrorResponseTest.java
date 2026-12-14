package com.microservice.product.infrastructure.web.error;

import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;

class SecurityErrorResponseTest {

    private final ErrorResponseFactory factory = new ErrorResponseFactory(FIXED_CLOCK);

    @Test
    void badCredentialsMapTo401WithGenericMessage() {
        ErrorResponse body = factory.create(new BadCredentialsException("Invalid Credentials for user admin"),
                "POST", "/api/v1/auth/token");

        assertThat(body.status()).isEqualTo(401);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.UNAUTHENTICATED).doesNotContain("admin");
    }

    @Test
    void invalidTokenMapsTo401WithoutRevealingReason() {
        ErrorResponse body = factory.create(new InvalidBearerTokenException("Jwt expired at 2026-01-01T10:30:00Z"),
                "GET", "/api/v1/products");

        assertThat(body.status()).isEqualTo(401);
        assertThat(body.detail()).doesNotContain("expired");
    }

    @Test
    void accessDeniedMapsTo403() {
        ErrorResponse body = factory.create(new AccessDeniedException("Access Denied"), "DELETE", "/x/1");

        assertThat(body.status()).isEqualTo(403);
        assertThat(body.detail()).isEqualTo(ErrorResponseFactory.FORBIDDEN);
    }
}
