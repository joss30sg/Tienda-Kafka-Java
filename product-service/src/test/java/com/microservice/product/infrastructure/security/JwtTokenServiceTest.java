package com.microservice.product.infrastructure.security;

import com.microservice.product.TestSecrets;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.test.StepVerifier;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Emite tokens con {@link JwtTokenService} y los valida con el mismo decodificador que usa la API.
 */
class JwtTokenServiceTest {

    private static final String SECRET = TestSecrets.random();

    private final JwtConfiguration jwtConfiguration = new JwtConfiguration();

    private static SecurityProperties properties(String issuer) {
        return new SecurityProperties(
                new SecurityProperties.Jwt(issuer, SECRET, Duration.ofMinutes(30)),
                List.of(new SecurityProperties.UserAccount("admin", TestSecrets.random(), List.of("ADMIN"))));
    }

    private static Authentication admin() {
        return UsernamePasswordAuthenticationToken.authenticated(
                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    private JwtTokenService tokenService(SecurityProperties props, Clock clock) {
        SecretKey key = jwtConfiguration.jwtSigningKey(props);
        return new JwtTokenService(jwtConfiguration.jwtEncoder(key), props, clock);
    }

    private ReactiveJwtDecoder decoder(SecurityProperties props) {
        return jwtConfiguration.jwtDecoder(jwtConfiguration.jwtSigningKey(props), props);
    }

    @Test
    void issuesSignedTokenWithSubjectIssuerRolesAndExpiration() {
        SecurityProperties props = properties("product-service");

        StepVerifier.create(tokenService(props, Clock.systemUTC()).issue(admin())
                        .flatMap(token -> {
                            assertThat(token.tokenType()).isEqualTo("Bearer");
                            assertThat(token.expiresIn()).isEqualTo(1800);
                            return decoder(props).decode(token.accessToken());
                        }))
                .assertNext((Jwt jwt) -> {
                    assertThat(jwt.getSubject()).isEqualTo("admin");
                    assertThat(jwt.getClaimAsString("iss")).isEqualTo("product-service");
                    assertThat(jwt.getClaimAsStringList(JwtTokenService.ROLES_CLAIM)).containsExactly("ADMIN");
                    assertThat(jwt.getId()).isNotBlank();
                    assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(30));
                })
                .verifyComplete();
    }

    @Test
    void rejectsExpiredToken() {
        SecurityProperties props = properties("product-service");
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);

        StepVerifier.create(tokenService(props, twoHoursAgo).issue(admin())
                        .flatMap(token -> decoder(props).decode(token.accessToken())))
                .expectError(JwtValidationException.class)
                .verify();
    }

    @Test
    void rejectsTokenFromAnotherIssuer() {
        StepVerifier.create(tokenService(properties("otro-emisor"), Clock.systemUTC()).issue(admin())
                        .flatMap(token -> decoder(properties("product-service")).decode(token.accessToken())))
                .expectError(JwtValidationException.class)
                .verify();
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        SecurityProperties other = new SecurityProperties(
                new SecurityProperties.Jwt("product-service", TestSecrets.random(), Duration.ofMinutes(30)),
                properties("product-service").users());

        StepVerifier.create(tokenService(other, Clock.systemUTC()).issue(admin())
                        .flatMap(token -> decoder(properties("product-service")).decode(token.accessToken())))
                .expectError()
                .verify();
    }
}
