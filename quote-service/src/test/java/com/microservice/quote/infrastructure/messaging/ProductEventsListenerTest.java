package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.EventContract;
import com.microservice.quote.application.dto.ProductChange;
import com.microservice.quote.application.port.in.ApplyProductChangeUseCase;
import com.microservice.quote.domain.model.Category;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El listener traduce el mensaje de Kafka y descarta los inválidos antes de llegar al caso de uso. */
@DisplayName("ProductEventsListener · validación de eventos")
class ProductEventsListenerTest {

    private static final String FULL_EVENT = """
            {"eventId":"e-1","type":"%s","productId":7,"code":"ELE-07","name":"Parlante","brand":"Sonora",
             "category":"ELECTRONICA","price":150.00,"stock":8,"version":3,"occurredAt":"2026-12-14T10:00:00"}""";

    private final ApplyProductChangeUseCase applyChange = mock(ApplyProductChangeUseCase.class);
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private ProductEventsListener listener;

    @BeforeEach
    void setUp() {
        listener = new ProductEventsListener(applyChange, mapper, meters);
    }

    private void receive(String json) throws JsonProcessingException {
        listener.onProductEvent(new ConsumerRecord<>("test.products", 0, 0L, "7", json));
    }

    @Test
    void aCompleteEventIsApplied() throws Exception {
        when(applyChange.execute(any())).thenReturn(Mono.just(true));

        receive(FULL_EVENT.formatted("UPDATED"));

        ArgumentCaptor<ProductChange> change = ArgumentCaptor.forClass(ProductChange.class);
        verify(applyChange).execute(change.capture());
        assertThat(change.getValue().type()).isEqualTo(ProductChange.ChangeType.UPDATED);
        assertThat(change.getValue().category()).isEqualTo(Category.ELECTRONICA);
        assertThat(change.getValue().version()).isEqualTo(3);
        assertThat(changes("UPDATED", "applied")).isEqualTo(1);
    }

    /** Contrato visto por el consumidor: quote-service entiende los ejemplos del catálogo de eventos. */
    @ParameterizedTest(name = "acepta el ejemplo del contrato {0}")
    @CsvSource({"product-created.json, CREATED, 0", "product-updated.json, UPDATED, 1", "product-deleted.json, DELETED, 2"})
    void acceptsTheContractExamples(String example, ProductChange.ChangeType type, long version) throws Exception {
        when(applyChange.execute(any())).thenReturn(Mono.just(true));

        receive(EventContract.example(example));

        ArgumentCaptor<ProductChange> change = ArgumentCaptor.forClass(ProductChange.class);
        verify(applyChange).execute(change.capture());
        assertThat(change.getValue().type()).isEqualTo(type);
        assertThat(change.getValue().productId()).isEqualTo(1L);
        assertThat(change.getValue().code()).isEqualTo("ELE-AUD-01");
        assertThat(change.getValue().version()).isEqualTo(version);
    }

    @Test
    void aDeletionOnlyNeedsTypeIdCodeAndVersion() throws Exception {
        when(applyChange.execute(any())).thenReturn(Mono.just(false));

        receive("""
                {"type":"DELETED","productId":7,"code":"ELE-07","version":4}""");

        verify(applyChange).execute(any());
        // El caso de uso lo descartó (repetido o atrasado): la métrica lo cuenta como descartado
        assertThat(changes("DELETED", "discarded")).isEqualTo(1);
    }

    /** Métrica de Grafana: cambios de catálogo por tipo y resultado. */
    private double changes(String type, String result) {
        return meters.get(ProductEventsListener.CHANGES_METRIC).tag("type", type).tag("result", result).counter().count();
    }

    @ParameterizedTest(name = "falta {0}")
    @ValueSource(strings = {"type", "productId", "code"})
    void anEventWithoutIdentityGoesToTheDeadLetterTopic(String missing) {
        String json = FULL_EVENT.formatted("CREATED").replaceFirst("\"" + missing + "\":[^,]+,", "");

        assertThatThrownBy(() -> receive(json)).isInstanceOf(InvalidProductEventException.class);
        verify(applyChange, never()).execute(any());
    }

    @ParameterizedTest(name = "falta {0}")
    @ValueSource(strings = {"name", "brand", "category", "price", "stock"})
    void aCreationOrUpdateWithoutDataGoesToTheDeadLetterTopic(String missing) {
        String json = FULL_EVENT.formatted("CREATED").replaceFirst("\"" + missing + "\":[^,]+,", "");

        assertThatThrownBy(() -> receive(json))
                .isInstanceOf(InvalidProductEventException.class)
                .hasMessageContaining("ELE-07");
        verify(applyChange, never()).execute(any());
    }

    @Test
    void brokenJsonIsNotRetried() {
        assertThatThrownBy(() -> receive("{esto no es json")).isInstanceOf(JsonProcessingException.class);
        verify(applyChange, never()).execute(any());
    }
}
