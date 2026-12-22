package com.microservice.quote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microservice.quote.infrastructure.messaging.QuoteOutboxRelay;
import com.microservice.quote.infrastructure.web.CatalogItemResponse;
import com.microservice.quote.infrastructure.web.ErrorResponse;
import com.microservice.quote.infrastructure.web.QuoteResponse;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Flujo completo con un broker Kafka embebido: eventos de productos → catálogo local → cotización →
 * evento de cotización publicado. También cubre idempotencia, eliminación, DLT y seguridad.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
// Activa el tracing y las métricas (las pruebas los apagan por defecto) para comprobarlos
@AutoConfigureObservability
@EmbeddedKafka(partitions = 1, topics = {
        QuoteServiceKafkaIntegrationTest.PRODUCTS, QuoteServiceKafkaIntegrationTest.DLT, QuoteServiceKafkaIntegrationTest.QUOTES})
class QuoteServiceKafkaIntegrationTest {

    static final String PRODUCTS = "test.products";
    static final String DLT = "test.products.DLT";
    static final String QUOTES = "test.quotes";
    private static final String SECRET = randomSecret();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("APP_JWT_SECRET", () -> SECRET);
        registry.add("spring.kafka.bootstrap-servers", () -> System.getProperty("spring.embedded.kafka.brokers"));
        registry.add("app.messaging.products-topic", () -> PRODUCTS);
        registry.add("app.messaging.products-dlt-topic", () -> DLT);
        registry.add("app.messaging.quotes-topic", () -> QUOTES);
        registry.add("app.messaging.retry.interval-ms", () -> "100");
        // La prueba ejecuta el relay a mano
        registry.add("app.messaging.relay.interval-ms", () -> "3600000");
        // PostgreSQL real (Testcontainers), con una base propia para esta prueba
        PostgresTestDatabase.named("integration").register(registry);
    }

    @Autowired
    private WebTestClient client;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private EmbeddedKafkaBroker broker;
    @Autowired
    private QuoteOutboxRelay relay;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private MeterRegistry meters;

    private static String randomSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** Token como los que emite product-service: misma clave, emisor y claim de roles. */
    private static String token(String subject, List<String> roles) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("product-service")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(600))
                .claim("roles", roles)
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private WebTestClient as(String subject, String... roles) {
        return client.mutate()
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token(subject, List.of(roles)))
                .build();
    }

    private void sendProductEvent(long productId, String type, String code, String price, long version) {
        String json = """
                {"eventId":"%s","type":"%s","productId":%d,"code":"%s","name":"Producto %s","brand":"Sonora",
                 "category":"ELECTRONICA","price":%s,"stock":40,"version":%d,
                 "occurredAt":"2026-12-14T10:00:00"}""".formatted("evt-" + code + "-" + version + "-" + type,
                type, productId, code, code, price, version);
        kafka.send(PRODUCTS, String.valueOf(productId), json).join();
    }

    private List<CatalogItemResponse> catalog() {
        return as("analista", "USER").get().uri("/api/v1/catalog").exchange()
                .expectStatus().isOk()
                .expectBodyList(CatalogItemResponse.class).returnResult().getResponseBody();
    }

    private static void await(Supplier<Boolean> condition, String description) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(condition.get())) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("No se cumplió a tiempo: " + description);
    }

    private Consumer<String, String> consumerOf(String topic, String group) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(group, "false", broker);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(),
                new StringDeserializer()).createConsumer();
        broker.consumeFromAnEmbeddedTopic(consumer, topic);
        return consumer;
    }

    @Test
    void productEventsFeedTheCatalogAndQuotesArePublished() throws Exception {
        sendProductEvent(1L, "CREATED", "ELE-01", "100.00", 0);
        await(() -> catalog().stream().anyMatch(p -> p.code().equals("ELE-01")), "el catálogo recibe ELE-01");

        QuoteResponse quote = as("analista", "USER").post().uri("/api/v1/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("productCode", "ele-01", "quantity", 12, "customerType", "FRECUENTE"))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().exists(HttpHeaders.LOCATION)
                .expectBody(QuoteResponse.class).returnResult().getResponseBody();
        assertThat(quote).isNotNull();
        assertThat(quote.unitPrice()).isEqualByComparingTo("90.25");
        assertThat(quote.total()).isEqualByComparingTo("1083.00");
        assertThat(quote.requestedBy()).isEqualTo("analista");

        as("analista", "USER").get().uri("/api/v1/quotes/" + quote.id()).exchange()
                .expectStatus().isOk()
                .expectBody(QuoteResponse.class).value(found -> assertThat(found.id()).isEqualTo(quote.id()));

        try (Consumer<String, String> consumer = consumerOf(QUOTES, "quotes-test")) {
            assertThat(relay.relayOnce().block()).isEqualTo(1L);
            ConsumerRecord<String, String> published = KafkaTestUtils.getSingleRecord(consumer, QUOTES, Duration.ofSeconds(10));
            assertThat(published.key()).isEqualTo(quote.id());
            JsonNode event = mapper.readTree(published.value());
            assertThat(event.get("productCode").asText()).isEqualTo("ELE-01");
            assertThat(event.get("total").decimalValue()).isEqualByComparingTo("1083.00");
            // La cotización publicada lleva la traza de la petición POST /api/v1/quotes (ver OutboxTracing)
            assertThat(published.headers().lastHeader("traceparent")).as("traceparent en el mensaje").isNotNull();
            // Contrato de eventos: el mensaje real cumple contracts/events/quote-created.v1.schema.json
            System.out.printf("[KAFKA] %s | clave=%s | eventType=%s | %s%n", published.topic(), published.key(),
                    new String(published.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8), published.value());
            EventContract.assertMatches(EventContract.QUOTE_CREATED, published.value());
            assertThat(relay.relayOnce().block()).isZero();
        }

        // Métrica de negocio para Grafana: cotizaciones creadas por tipo de cliente
        assertThat(meters.get("tienda.quotes").tag("customer_type", "FRECUENTE").counter().count())
                .isGreaterThanOrEqualTo(1);
        // Prometheus la lee sin token desde /actuator/prometheus. La primera lectura puede tardar con la máquina
        // ocupada (se generan todos los histogramas), así que esta petición tiene más margen que las demás.
        String metrics = client.mutate().responseTimeout(Duration.ofSeconds(30)).build()
                .get().uri("/actuator/prometheus").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        assertThat(metrics).containsPattern("(?m)^tienda_quotes_total\\{.*customer_type=\"FRECUENTE\"");
    }

    @Test
    void olderEventsAreIgnoredAndDeletedProductsCannotBeQuoted() throws Exception {
        sendProductEvent(2L, "CREATED", "ELE-02", "60.00", 0);
        sendProductEvent(2L, "UPDATED", "ELE-02", "70.00", 2);
        await(() -> catalog().stream().anyMatch(p -> p.code().equals("ELE-02") && p.version() == 2), "versión 2");

        // Llega atrasado un evento de la versión 1: no debe pisar la versión 2
        sendProductEvent(2L, "UPDATED", "ELE-02", "10.00", 1);
        sendProductEvent(2L, "DELETED", "ELE-02", "70.00", 3);
        await(() -> catalog().stream().noneMatch(p -> p.code().equals("ELE-02")), "ELE-02 eliminado");

        as("analista", "USER").post().uri("/api/v1/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("productCode", "ELE-02", "quantity", 1, "customerType", "REGULAR"))
                .exchange()
                .expectStatus().isNotFound();

        // Métrica para Grafana: el evento atrasado (versión 1) se contó como descartado
        assertThat(meters.get("tienda.catalog.changes").tag("result", "discarded").counter().count())
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    void invalidMessagesGoToTheDeadLetterTopic() {
        try (Consumer<String, String> consumer = consumerOf(DLT, "dlt-test")) {
            kafka.send(PRODUCTS, "99", "{esto no es json").join();

            ConsumerRecord<String, String> dead = KafkaTestUtils.getSingleRecord(consumer, DLT, Duration.ofSeconds(15));
            assertThat(dead.value()).isEqualTo("{esto no es json");
            assertThat(dead.headers().lastHeader("kafka_dlt-exception-fqcn")).isNotNull();
            // Lleva la causa del error, pero no el stack trace de Java (no expone clases internas)
            assertThat(new String(dead.headers().lastHeader("kafka_dlt-exception-cause-fqcn").value(), StandardCharsets.UTF_8))
                    .isEqualTo("com.fasterxml.jackson.core.JsonParseException");
            assertThat(dead.headers().lastHeader("kafka_dlt-exception-stacktrace")).isNull();
            System.out.printf("[KAFKA] %s | clave=%s | causa=%s | %s%n", dead.topic(), dead.key(),
                    new String(dead.headers().lastHeader("kafka_dlt-exception-cause-fqcn").value(), StandardCharsets.UTF_8), dead.value());
        }
    }

    @Test
    void validatesRequestsAndRequiresARole() {
        client.get().uri("/api/v1/catalog").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody(ErrorResponse.class).value(error -> assertThat(error.status()).isEqualTo(401));
        as("sin-rol").get().uri("/api/v1/catalog").exchange()
                .expectStatus().isForbidden()
                .expectBody(ErrorResponse.class).value(error -> assertThat(error.status()).isEqualTo(403));
        as("analista", "USER").get().uri("/api/v1/quotes/no-existe").exchange().expectStatus().isNotFound();

        as("analista", "USER").post().uri("/api/v1/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("productCode", "", "quantity", 0))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody(ErrorResponse.class)
                .value(error -> assertThat(error.errors()).hasSize(3));

        as("analista", "USER").post().uri("/api/v1/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{no-json")
                .exchange()
                .expectStatus().isBadRequest();

        client.get().uri("/").exchange().expectStatus().isFound();
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}
