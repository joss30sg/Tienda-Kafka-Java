package com.microservice.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.product.domain.model.Category;
import com.microservice.product.infrastructure.messaging.OutboxRelay;
import com.microservice.product.infrastructure.security.dto.TokenRequest;
import com.microservice.product.infrastructure.security.dto.TokenResponse;
import com.microservice.product.infrastructure.web.controller.AuthController;
import com.microservice.product.infrastructure.web.controller.ProductController;
import com.microservice.product.infrastructure.web.dto.ProductRequest;
import com.microservice.product.infrastructure.web.dto.ProductResponse;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Flujo completo con un broker Kafka embebido: la API cambia productos, los eventos quedan en el outbox
 * y {@link OutboxRelay} los publica en orden en el tópico de productos.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
// Activa el tracing (las pruebas lo apagan por defecto) para comprobar que la traza viaja por el outbox
@AutoConfigureObservability
@EmbeddedKafka(partitions = 1, topics = OutboxKafkaIntegrationTest.TOPIC)
class OutboxKafkaIntegrationTest {

    static final String TOPIC = "store.products.test";
    private static final String ADMIN_PASSWORD = TestSecrets.random();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("APP_JWT_SECRET", TestSecrets::random);
        registry.add("APP_ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        registry.add("APP_VIEWER_PASSWORD", TestSecrets::random);
        registry.add("spring.kafka.bootstrap-servers", () -> System.getProperty("spring.embedded.kafka.brokers"));
        registry.add("app.messaging.products-topic", () -> TOPIC);
        // La prueba ejecuta el relay a mano: así controla cuándo se envía
        registry.add("app.messaging.relay.interval-ms", () -> "3600000");
        // Base propia: el outbox solo contiene los eventos que genera esta prueba
        PostgresTestDatabase.named("outbox").register(registry);
    }

    @Autowired
    private WebTestClient client;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private DatabaseClient database;

    @Autowired
    private ObjectMapper mapper;

    private Consumer<String, String> consumer;

    @BeforeEach
    void subscribe() {
        Map<String, Object> props = KafkaTestUtils.consumerProps("outbox-test", "false", broker);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer())
                .createConsumer();
        broker.consumeFromAnEmbeddedTopic(consumer, TOPIC);
    }

    @AfterEach
    void close() {
        consumer.close();
    }

    private WebTestClient admin() {
        TokenResponse token = client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("admin", ADMIN_PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody(TokenResponse.class)
                .returnResult().getResponseBody();
        assertThat(token).isNotNull();
        return client.mutate().defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token.accessToken()).build();
    }

    /** Espera los eventos de un producto (clave del mensaje), ignorando los de cualquier otro. */
    private List<ConsumerRecord<String, String>> receive(int expected, String key) {
        List<ConsumerRecord<String, String>> received = new ArrayList<>();
        long deadline = System.currentTimeMillis() + 15_000;
        while (received.size() < expected && System.currentTimeMillis() < deadline) {
            KafkaTestUtils.getRecords(consumer, Duration.ofMillis(500)).forEach(record -> {
                if (key.equals(record.key())) {
                    received.add(record);
                }
            });
        }
        return received;
    }

    @Test
    void createUpdateAndDelete_publishOrderedEventsThroughTheOutbox() throws Exception {
        WebTestClient admin = admin();
        ProductRequest request = new ProductRequest("KAF-01", "Parlante Kafka", "Sonora", Category.ELECTRONICA,
                "Prueba de eventos", new BigDecimal("40.00"), 90000);

        ProductResponse created = admin.post().uri(ProductController.BASE_PATH)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(request)
                .exchange().expectStatus().isCreated()
                .expectBody(ProductResponse.class).returnResult().getResponseBody();
        assertThat(created).isNotNull();

        ProductRequest change = new ProductRequest("KAF-01", "Parlante Kafka Plus", "Sonora", Category.ELECTRONICA,
                "Prueba de eventos", new BigDecimal("45.00"), 95000);
        admin.put().uri(ProductController.BASE_PATH + "/" + created.id())
                .header(HttpHeaders.IF_MATCH, "\"" + created.version() + "\"")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(change)
                .exchange().expectStatus().isOk();
        admin.delete().uri(ProductController.BASE_PATH + "/" + created.id())
                .exchange().expectStatus().isNoContent();

        // Antes de ejecutar el relay, los 3 eventos están guardados y pendientes en el outbox
        Long pending = database.sql("SELECT COUNT(*) AS n FROM product_outbox WHERE published_at IS NULL")
                .map(row -> row.get("n", Long.class)).one().block();
        assertThat(pending).isEqualTo(3L);

        assertThat(relay.relayOnce().block()).isEqualTo(3L);
        // Solo los eventos de este producto: el tópico podría tener mensajes de otras pruebas
        List<ConsumerRecord<String, String>> records = receive(3, String.valueOf(created.id()));

        assertThat(records).hasSize(3);
        // Contrato de eventos: cada mensaje real cumple contracts/events/product-event.v1.schema.json
        records.forEach(record -> {
            System.out.printf("[KAFKA] %s | clave=%s | eventType=%s | %s%n", record.topic(), record.key(),
                    new String(record.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8), record.value());
            EventContract.assertMatches(EventContract.PRODUCT_EVENT, record.value());
        });
        assertThat(records).allSatisfy(record -> assertThat(record.key()).isEqualTo(String.valueOf(created.id())));
        assertThat(records).extracting(r -> new String(r.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8))
                .containsExactly("CREATED", "UPDATED", "DELETED");

        JsonNode updated = mapper.readTree(records.get(1).value());
        assertThat(updated.get("name").asText()).isEqualTo("Parlante Kafka Plus");
        assertThat(updated.get("price").decimalValue()).isEqualByComparingTo("45.00");
        assertThat(updated.get("version").asLong()).isGreaterThan(mapper.readTree(records.get(0).value()).get("version").asLong());

        // La traza de cada petición viaja con su evento: el mensaje lleva el mismo traceId que quedó en el outbox
        Map<String, String> savedTraces = database.sql("SELECT event_id, traceparent FROM product_outbox")
                .map(row -> Map.entry(row.get("event_id", String.class), row.get("traceparent", String.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue).block();
        assertThat(records).allSatisfy(record -> {
            String saved = savedTraces.get(new String(record.headers().lastHeader("eventId").value(), StandardCharsets.UTF_8));
            assertThat(saved).as("traceparent guardado con el evento").isNotNull();
            String sent = new String(record.headers().lastHeader("traceparent").value(), StandardCharsets.UTF_8);
            assertThat(sent.split("-")[1]).as("traceId del mensaje").isEqualTo(saved.split("-")[1]);
        });

        // Todo quedó marcado: una segunda pasada no reenvía nada
        assertThat(relay.relayOnce().block()).isZero();
    }
}
