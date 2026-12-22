package com.microservice.quote;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.microservice.quote.domain.event.QuoteCreatedEvent;
import com.microservice.quote.domain.model.Category;
import com.microservice.quote.domain.model.CustomerType;
import com.microservice.quote.domain.model.Quote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El catálogo de eventos es coherente y lo que publica quote-service lo cumple. */
@DisplayName("Contrato de eventos · quote-service")
class EventContractTest {

    /** Mismo formato que Spring Boot en la aplicación: fechas como texto ISO-8601, no como arreglos de números. */
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @Test
    void theQuoteExampleIsValid() {
        EventContract.assertMatches(EventContract.QUOTE_CREATED, EventContract.example("quote-created.json"));
    }

    @ParameterizedTest(name = "el ejemplo {0} cumple el contrato que consume quote-service")
    @ValueSource(strings = {"product-created.json", "product-updated.json", "product-deleted.json"})
    void theProductExamplesAreValid(String example) {
        EventContract.assertMatches(EventContract.PRODUCT_EVENT, EventContract.example(example));
    }

    @Test
    void theQuoteCreatedEventMatchesTheContract() throws Exception {
        Quote quote = new Quote(UUID.randomUUID().toString(), 1L, "ELE-AUD-01", "Audífonos", "Sonora",
                Category.ELECTRONICA, 12, CustomerType.FRECUENTE, new BigDecimal("100.00"), new BigDecimal("90.25"),
                new BigDecimal("1083.00"), "admin", LocalDateTime.of(2026, 12, 14, 10, 5));

        EventContract.assertMatches(EventContract.QUOTE_CREATED, mapper.writeValueAsString(QuoteCreatedEvent.of(quote)));
    }

    @Test
    void theContractRejectsAQuantityAboveTheLimit() {
        String tooMany = EventContract.example("quote-created.json").replace("\"quantity\": 12,", "\"quantity\": 5000,");

        assertThatThrownBy(() -> EventContract.assertMatches(EventContract.QUOTE_CREATED, tooMany))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("quantity");
    }
}
