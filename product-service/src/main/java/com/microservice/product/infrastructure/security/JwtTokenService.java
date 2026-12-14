package com.microservice.product.infrastructure.security;

import com.microservice.product.infrastructure.security.dto.TokenResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emite tokens JWT firmados (HS256) para un usuario ya autenticado.
 * Claims: iss, sub, iat, exp, jti y roles.
 */
@Component
public class JwtTokenService {

    public static final String ROLES_CLAIM = "roles";
    static final String TOKEN_TYPE = "Bearer";
    private static final String ROLE_PREFIX = "ROLE_";

    private final JwtEncoder encoder;
    private final SecurityProperties.Jwt properties;
    private final Clock clock;

    public JwtTokenService(JwtEncoder encoder, SecurityProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties.jwt();
        this.clock = clock;
    }

    public Mono<TokenResponse> issue(Authentication authentication) {
        return Mono.fromCallable(() -> buildClaims(authentication, Instant.now(clock)))
                .map(claims -> JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .map(parameters -> encoder.encode(parameters).getTokenValue())
                .map(token -> new TokenResponse(token, TOKEN_TYPE, properties.expiration().toSeconds()));
    }

    private JwtClaimsSet buildClaims(Authentication authentication, Instant now) {
        return JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(authentication.getName())
                .issuedAt(now)
                .expiresAt(now.plus(properties.expiration()))
                .id(UUID.randomUUID().toString())
                .claim(ROLES_CLAIM, rolesOf(authentication))
                .build();
    }

    private static List<String> rolesOf(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(authority -> authority.replaceFirst("^" + ROLE_PREFIX, ""))
                .sorted()
                .toList();
    }
}
