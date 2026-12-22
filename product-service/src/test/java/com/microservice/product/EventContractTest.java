package com.microservice.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.microservice.product.domain.event.ProductEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static com.microservice.product.ProductFixtures.NOW;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El catálogo de eventos es coherente y lo que publica product-service lo cumple. */
@DisplayName("Contrato de eventos · product-service")
class EventContractTest {

    /** Mismo formato que Spring Boot en la aplicación: fechas como texto ISO-8601, no como arreglos de números. */
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @ParameterizedTest(name = "el ejemplo {0} cumple el contrato")
    @ValueSource(strings = {"product-created.json", "product-updated.json", "product-deleted.json"})
    void theCatalogExamplesAreValid(String example) {
        EventContract.assertMatches(EventContract.PRODUCT_EVENT, EventContract.example(example));
    }

    @Test
    void createdUpdatedAndDeletedEventsMatchTheContract() throws Exception {
        for (ProductEvent event : new ProductEvent[]{
                ProductEvent.created(product(1L, "ELE-AUD-01", "Audífonos", 0L), NOW),
                ProductEvent.updated(product(1L, "ELE-AUD-01", "Audífonos Pro", 1L), NOW),
                ProductEvent.deleted(product(1L, "ELE-AUD-01", "Audífonos Pro", 1L), NOW)}) {
            EventContract.assertMatches(EventContract.PRODUCT_EVENT, mapper.writeValueAsString(event));
        }
    }

    @Test
    void theContractRejectsAMessageWithoutVersion() {
        String withoutVersion = EventContract.example("product-created.json").replace("\"version\": 0,", "");

        assertThatThrownBy(() -> EventContract.assertMatches(EventContract.PRODUCT_EVENT, withoutVersion))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("version");
    }

    @Test
    void theContractRejectsUnknownFields() {
        String withExtraField = EventContract.example("product-created.json")
                .replace("\"stock\": 40,", "\"stock\": 40, \"discount\": 10,");

        assertThatThrownBy(() -> EventContract.assertMatches(EventContract.PRODUCT_EVENT, withExtraField))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("discount");
    }
}
