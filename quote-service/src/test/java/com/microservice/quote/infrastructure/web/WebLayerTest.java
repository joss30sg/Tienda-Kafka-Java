package com.microservice.quote.infrastructure.web;

import com.microservice.quote.application.dto.QuoteCommand;
import com.microservice.quote.application.port.in.CreateQuoteUseCase;
import com.microservice.quote.application.port.in.GetQuoteUseCase;
import com.microservice.quote.application.port.in.ListCatalogUseCase;
import com.microservice.quote.domain.exception.DomainException;
import com.microservice.quote.domain.exception.InvalidQuoteException;
import com.microservice.quote.domain.exception.ProductNotAvailableException;
import com.microservice.quote.domain.exception.QuoteNotFoundException;
import com.microservice.quote.domain.model.CatalogProduct;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;
import com.microservice.quote.infrastructure.security.JsonSecurityErrorHandler;
import com.microservice.quote.infrastructure.security.SecurityConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Capa web aislada: controladores, validación, formato de errores (RFC 9457) y reglas de seguridad.
 * Los casos de uso son dobles de prueba; no hay Kafka ni base de datos.
 */
@WebFluxTest(controllers = {QuoteController.class, CatalogController.class, HomeController.class})
@Import({SecurityConfiguration.class, JsonSecurityErrorHandler.class})
@TestPropertySource(properties = {
        "app.security.jwt.issuer=product-service",
        "app.security.jwt.secret=clave-solo-para-pruebas-de-la-capa-web-123456"})
@DisplayName("Capa web de quote-service")
class WebLayerTest {

    private static final String QUOTES = QuoteController.BASE_PATH;
    private static final String CATALOG = CatalogController.BASE_PATH;

    @Autowired
    private WebTestClient client;

    @MockitoBean
    private CreateQuoteUseCase createQuote;
    @MockitoBean
    private GetQuoteUseCase getQuote;
    @MockitoBean
    private ListCatalogUseCase listCatalog;

    private WebTestClient as(String user, String... roles) {
        SimpleGrantedAuthority[] authorities = java.util.Arrays.stream(roles)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toArray(SimpleGrantedAuthority[]::new);
        return client.mutateWith(SecurityMockServerConfigurers.mockJwt()
                .jwt(jwt -> jwt.subject(user))
                .authorities(authorities));
    }

    private static Quote quote() {
        return new Quote("q-1", 3L, "ELE-03", "Audífonos inalámbricos", "Sonora", Category.ELECTRONICA, 12,
                CustomerType.FRECUENTE, new BigDecimal("100.00"), new BigDecimal("90.25"),
                new BigDecimal("1083.00"), "analista", LocalDateTime.of(2026, 12, 14, 10, 0));
    }

    private static Map<String, Object> validRequest() {
        return Map.of("productCode", "ELE-03", "quantity", 12, "customerType", "FRECUENTE");
    }

    private WebTestClient.ResponseSpec postQuote(Object body) {
        return as("analista", "USER").post().uri(QUOTES)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange();
    }

    @Nested
    @DisplayName("Cotizaciones")
    class Quotes {

        @Test
        void createsAQuoteForTheAuthenticatedUser() {
            when(createQuote.execute(any())).thenReturn(Mono.just(quote()));

            postQuote(validRequest())
                    .expectStatus().isCreated()
                    .expectHeader().valueEquals(HttpHeaders.LOCATION, QUOTES + "/q-1")
                    .expectBody(QuoteResponse.class).value(body -> {
                        assertThat(body.unitPrice()).isEqualByComparingTo("90.25");
                        assertThat(body.total()).isEqualByComparingTo("1083.00");
                    });

            ArgumentCaptor<QuoteCommand> command = ArgumentCaptor.forClass(QuoteCommand.class);
            verify(createQuote).execute(command.capture());
            assertThat(command.getValue())
                    .isEqualTo(new QuoteCommand("ELE-03", 12, CustomerType.FRECUENTE, "analista"));
        }

        @Test
        void findsAQuoteById() {
            when(getQuote.execute("q-1")).thenReturn(Mono.just(quote()));

            as("analista", "ADMIN").get().uri(QUOTES + "/q-1").exchange()
                    .expectStatus().isOk()
                    .expectBody(QuoteResponse.class).value(body -> assertThat(body.id()).isEqualTo("q-1"));
        }

        @Test
        void rejectsInvalidFieldsWithOneMessagePerField() {
            postQuote(Map.of("productCode", " ", "quantity", 1001))
                    .expectStatus().isBadRequest()
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody(ErrorResponse.class).value(error -> {
                        assertThat(error.detail()).isEqualTo(GlobalExceptionHandler.INVALID_REQUEST);
                        assertThat(error.errors()).hasSize(3)
                                .anyMatch(message -> message.startsWith("customerType:"))
                                .anyMatch(message -> message.startsWith("productCode:"))
                                .anyMatch(message -> message.startsWith("quantity:"))
                                .isSorted();
                    });
            verify(createQuote, never()).execute(any());
        }

        @Test
        void rejectsAMalformedBody() {
            postQuote("{no-json")
                    .expectStatus().isBadRequest()
                    .expectBody(ErrorResponse.class)
                    .value(error -> assertThat(error.detail()).isEqualTo(GlobalExceptionHandler.MALFORMED_BODY));
        }
    }

    @Nested
    @DisplayName("Errores de negocio y errores inesperados")
    class Errors {

        /** Error de negocio nuevo que el manejador no conoce: debe funcionar sin modificarlo. */
        static class UnmappedBusinessRule extends DomainException {
            UnmappedBusinessRule() {
                super("Regla de negocio incumplida");
            }
        }

        private void expectError(Throwable error, int status, String detail) {
            when(createQuote.execute(any())).thenReturn(Mono.error(error));

            postQuote(validRequest())
                    .expectStatus().isEqualTo(status)
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody(ErrorResponse.class).value(body -> {
                        assertThat(body.status()).isEqualTo(status);
                        assertThat(body.type()).isEqualTo(ErrorResponse.DEFAULT_TYPE);
                        assertThat(body.detail()).isEqualTo(detail);
                        assertThat(body.instance()).isEqualTo(QUOTES);
                        assertThat(body.timestamp()).isNotNull();
                    });
        }

        @Test
        void invalidQuoteIs400() {
            expectError(new InvalidQuoteException("Stock insuficiente"), 400, "Stock insuficiente");
        }

        @Test
        void unavailableProductIs404() {
            ProductNotAvailableException error = new ProductNotAvailableException("ELE-03");
            expectError(error, 404, error.getMessage());
        }

        @Test
        void unknownQuoteIs404() {
            when(getQuote.execute("x")).thenReturn(Mono.error(new QuoteNotFoundException("x")));

            as("analista", "USER").get().uri(QUOTES + "/x").exchange()
                    .expectStatus().isNotFound()
                    .expectBody(ErrorResponse.class)
                    .value(body -> assertThat(body.instance()).isEqualTo(QUOTES + "/x"));
        }

        @Test
        void anUnmappedDomainErrorIs422() {
            expectError(new UnmappedBusinessRule(), 422, "Regla de negocio incumplida");
        }

        @Test
        void aSpringHttpErrorKeepsItsStatus() {
            expectError(new ResponseStatusException(HttpStatus.CONFLICT), 409, "Conflict");
        }

        @Test
        void aNonStandardHttpStatusBecomes500() {
            expectError(new ResponseStatusException(HttpStatusCode.valueOf(599)), 500, "Internal Server Error");
        }

        @Test
        void anUnexpectedErrorIs500WithoutInternalDetails() {
            expectError(new IllegalStateException("conexión a la base: usuario sa"), 500,
                    GlobalExceptionHandler.GENERIC_ERROR);
        }
    }

    @Nested
    @DisplayName("Seguridad")
    class Security {

        @Test
        void withoutATokenIs401InProblemFormat() {
            client.get().uri(CATALOG).exchange()
                    .expectStatus().isUnauthorized()
                    .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody(ErrorResponse.class).value(body -> assertThat(body.status()).isEqualTo(401));
        }

        @Test
        void withoutARoleIs403InProblemFormat() {
            as("invitado").get().uri(CATALOG).exchange()
                    .expectStatus().isForbidden()
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody(ErrorResponse.class).value(body -> assertThat(body.status()).isEqualTo(403));
        }

        @Test
        void homeIsPublicAndRedirectsToSwagger() {
            client.get().uri("/").exchange()
                    .expectStatus().isFound()
                    .expectHeader().valueEquals(HttpHeaders.LOCATION, "/swagger-ui.html");
        }
    }

    @Test
    @DisplayName("El catálogo devuelve solo los datos públicos de cada producto")
    void listsTheCatalog() {
        when(listCatalog.execute()).thenReturn(Flux.just(new CatalogProduct(3L, "ELE-03", "Audífonos", "Sonora",
                Category.ELECTRONICA, new BigDecimal("100.00"), 40, 2L, true)));

        as("analista", "USER").get().uri(CATALOG).exchange()
                .expectStatus().isOk()
                .expectBodyList(CatalogItemResponse.class)
                .value(items -> assertThat(items).containsExactly(new CatalogItemResponse("ELE-03", "Audífonos",
                        "Sonora", Category.ELECTRONICA, new BigDecimal("100.00"), 40, 2L)));
    }
}
