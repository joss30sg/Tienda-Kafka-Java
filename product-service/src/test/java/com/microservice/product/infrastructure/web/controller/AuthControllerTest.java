package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.TestSecrets;
import com.microservice.product.infrastructure.security.JwtTokenService;
import com.microservice.product.infrastructure.security.dto.TokenRequest;
import com.microservice.product.infrastructure.security.dto.TokenResponse;
import com.microservice.product.infrastructure.web.error.ErrorResponseFactory;
import com.microservice.product.infrastructure.web.error.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

import java.util.List;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private ReactiveAuthenticationManager authenticationManager;
    @Mock
    private JwtTokenService tokenService;

    private LocalValidatorFactoryBean validator;
    private WebTestClient client;

    @BeforeEach
    void setUp() {
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        client = WebTestClient
                .bindToController(new AuthController(authenticationManager, tokenService))
                .controllerAdvice(new GlobalExceptionHandler(new ErrorResponseFactory(FIXED_CLOCK)))
                .validator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        validator.close();
    }

    @Test
    void returnsTokenForValidCredentials() {
        Authentication authenticated = UsernamePasswordAuthenticationToken.authenticated("admin", null, List.of());
        when(authenticationManager.authenticate(any())).thenReturn(Mono.just(authenticated));
        when(tokenService.issue(authenticated)).thenReturn(Mono.just(new TokenResponse("jwt-value", "Bearer", 1800)));

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("admin", TestSecrets.random()))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.accessToken").isEqualTo("jwt-value")
                .jsonPath("$.tokenType").isEqualTo("Bearer")
                .jsonPath("$.expiresIn").isEqualTo(1800);
    }

    @Test
    void returns401WithGenericMessageForBadCredentials() {
        when(authenticationManager.authenticate(any()))
                .thenReturn(Mono.error(new BadCredentialsException("Invalid Credentials")));

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("admin", TestSecrets.random()))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.detail").isEqualTo("Credenciales inválidas, token ausente o expirado");

        verifyNoInteractions(tokenService);
    }

    @Test
    void returns400WhenFieldsAreMissing() {
        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("", null))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.errors.length()").isEqualTo(2);

        verifyNoInteractions(authenticationManager, tokenService);
    }

    @Test
    void sendsTheSubmittedCredentialsToTheAuthenticationManager() {
        String password = TestSecrets.random();
        Authentication authenticated = UsernamePasswordAuthenticationToken.authenticated("consulta", null, List.of());
        when(authenticationManager.authenticate(any())).thenReturn(Mono.just(authenticated));
        when(tokenService.issue(authenticated)).thenReturn(Mono.just(new TokenResponse("jwt", "Bearer", 1800)));

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("consulta", password))
                .exchange()
                .expectStatus().isOk();

        ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("consulta");
        assertThat(captor.getValue().getCredentials()).isEqualTo(password);
        assertThat(captor.getValue().isAuthenticated()).isFalse();
    }

    @Test
    void returns400WhenJsonIsMalformed() {
        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{ \"username\": ")
                .exchange()
                .expectStatus().isBadRequest();

        verifyNoInteractions(authenticationManager, tokenService);
    }

    @Test
    void passwordIsMaskedInToString() {
        String password = TestSecrets.random();
        assertThat(new TokenRequest("admin", password).toString()).doesNotContain(password);
    }

    // ---------- Login OAuth2 "password" (formulario del botón Authorize de Swagger UI) ----------

    private static BodyInserters.FormInserter<String> passwordGrant(String username, String password) {
        return BodyInserters.fromFormData("grant_type", "password")
                .with("username", username)
                .with("password", password);
    }

    @Test
    void formLoginReturnsTokenInOAuth2Format() {
        String password = TestSecrets.random();
        Authentication authenticated = UsernamePasswordAuthenticationToken.authenticated("admin", null, List.of());
        when(authenticationManager.authenticate(any())).thenReturn(Mono.just(authenticated));
        when(tokenService.issue(authenticated)).thenReturn(Mono.just(new TokenResponse("jwt-value", "Bearer", 1800)));

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(passwordGrant("admin", password))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.access_token").isEqualTo("jwt-value")
                .jsonPath("$.token_type").isEqualTo("Bearer")
                .jsonPath("$.expires_in").isEqualTo(1800);

        ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("admin");
        assertThat(captor.getValue().getCredentials()).isEqualTo(password);
    }

    @Test
    void formLoginReturns401ForBadCredentials() {
        when(authenticationManager.authenticate(any()))
                .thenReturn(Mono.error(new BadCredentialsException("Invalid Credentials")));

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(passwordGrant("admin", TestSecrets.random()))
                .exchange()
                .expectStatus().isUnauthorized();

        verifyNoInteractions(tokenService);
    }

    @Test
    void formLoginReturns400WhenPasswordIsMissing() {
        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", "password").with("username", "admin"))
                .exchange()
                .expectStatus().isBadRequest();

        verifyNoInteractions(authenticationManager, tokenService);
    }

    @Test
    void formLoginReturns400ForUnsupportedGrantType() {
        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", "client_credentials")
                        .with("username", "admin").with("password", TestSecrets.random()))
                .exchange()
                .expectStatus().isBadRequest();

        verifyNoInteractions(authenticationManager, tokenService);
    }
}
