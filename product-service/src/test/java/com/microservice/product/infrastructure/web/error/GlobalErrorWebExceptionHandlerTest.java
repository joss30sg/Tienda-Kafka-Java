package com.microservice.product.infrastructure.web.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.test.StepVerifier;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static org.assertj.core.api.Assertions.assertThat;

class GlobalErrorWebExceptionHandlerTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final GlobalErrorWebExceptionHandler handler =
            new GlobalErrorWebExceptionHandler(new JsonErrorWriter(new ErrorResponseFactory(FIXED_CLOCK), mapper));

    @Test
    void writesStandardJsonForUnhandledErrors() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/no-existe"));

        StepVerifier.create(handler.handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND)))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange.getResponse().getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        StepVerifier.create(exchange.getResponse().getBodyAsString())
                .assertNext(json -> assertThat(json)
                        .contains("\"status\":404")
                        .contains("\"instance\":\"/no-existe\"")
                        .contains("\"timestamp\":\"2026-01-01T10:00:00Z\""))
                .verifyComplete();
    }

    @Test
    void ifTheResponseWasAlreadySentTheErrorIsPropagated() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x"));
        exchange.getResponse().setComplete().block();
        RuntimeException error = new RuntimeException("fallo después de responder");

        StepVerifier.create(handler.handle(exchange, error))
                .expectErrorMatches(propagated -> propagated == error)
                .verify();
    }

    @Test
    void hidesInternalDetailsOnUnexpectedErrors() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x"));

        StepVerifier.create(handler.handle(exchange, new RuntimeException("NullPointer in SecretService")))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        StepVerifier.create(exchange.getResponse().getBodyAsString())
                .assertNext(json -> assertThat(json)
                        .contains(ErrorResponseFactory.GENERIC_ERROR)
                        .doesNotContain("SecretService"))
                .verifyComplete();
    }
}
