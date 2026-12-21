package com.microservice.product;

import com.microservice.product.domain.model.Category;
import com.microservice.product.infrastructure.security.JwtTokenService;
import com.microservice.product.infrastructure.security.SecurityProperties;
import com.microservice.product.infrastructure.security.dto.OAuth2TokenResponse;
import com.microservice.product.infrastructure.security.dto.TokenRequest;
import com.microservice.product.infrastructure.security.dto.TokenResponse;
import com.microservice.product.infrastructure.web.controller.AuthController;
import com.microservice.product.infrastructure.web.controller.ProductController;
import com.microservice.product.infrastructure.web.dto.ProductRequest;
import com.microservice.product.infrastructure.web.dto.ProductResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de integración contra H2 en memoria con la seguridad JWT real.
 * El secreto JWT y las contraseñas se generan al azar en cada ejecución (ninguno está en el repositorio)
 * y se inyectan como las variables de entorno que usa application.yml.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class ProductCrudIntegrationTest {

    private static final String BASE = ProductController.BASE_PATH;
    private static final String ADMIN_PASSWORD = TestSecrets.random();
    private static final String VIEWER_PASSWORD = TestSecrets.random();

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("APP_JWT_SECRET", TestSecrets::random);
        registry.add("APP_ADMIN_PASSWORD", () -> ADMIN_PASSWORD);
        registry.add("APP_VIEWER_PASSWORD", () -> VIEWER_PASSWORD);
        // Esta prueba no levanta Kafka: el outbox guarda los eventos pero no se envían (ver OutboxKafkaIntegrationTest)
        registry.add("APP_OUTBOX_RELAY_ENABLED", () -> "false");
        registry.add("spring.kafka.admin.auto-create", () -> "false");
        // Base propia: sus eventos pendientes no deben llegar al outbox de otras pruebas de la misma JVM
        registry.add("spring.r2dbc.url", () -> TestDatabases.isolatedUrl("crud"));
    }

    @Autowired
    private WebTestClient client;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private SecurityProperties securityProperties;

    private WebTestClient admin;
    private WebTestClient viewer;

    @BeforeEach
    void authenticate() {
        admin = withToken(login("admin", ADMIN_PASSWORD));
        viewer = withToken(login("consulta", VIEWER_PASSWORD));
    }

    private String login(String username, String password) {
        TokenResponse token = client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest(username, password))
                .exchange()
                .expectStatus().isOk()
                .expectBody(TokenResponse.class)
                .returnResult().getResponseBody();
        assertThat(token).isNotNull();
        assertThat(token.tokenType()).isEqualTo("Bearer");
        return token.accessToken();
    }

    private WebTestClient withToken(String token) {
        return client.mutate().defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token).build();
    }

    private static ProductRequest request(String code, String name, String price, String stock) {
        return new ProductRequest(code, name, "Sonora", Category.ROPA,
                "Algodón pima", new BigDecimal(price), Integer.valueOf(stock));
    }

    // ---------- CRUD con rol ADMIN ----------

    @Test
    void fullCrudFlowAsAdmin() {
        ProductResponse created = admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("rop-001", "Polo deportivo", "120.00", "500000"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(ProductResponse.class)
                .returnResult().getResponseBody();

        assertThat(created).isNotNull();
        assertThat(created.id()).isNotNull();
        assertThat(created.code()).isEqualTo("ROP-001");
        assertThat(created.category()).isEqualTo(Category.ROPA);

        admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("ROP-001", "Otro", "10.00", "1000"))
                .exchange()
                .expectStatus().isEqualTo(409);

        admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("ROP-002", "Inválido", "500.00", "-1"))
                .exchange()
                .expectStatus().isBadRequest();

        admin.get().uri(BASE + "?size=100")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.content[?(@.code == 'ROP-001')]").exists()
                .jsonPath("$.content[?(@.code == 'ROP-002')]").doesNotExist()
                .jsonPath("$.totalElements").value(total -> assertThat(((Number) total).longValue()).isPositive());

        admin.get().uri(BASE + "/" + created.id())
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ETAG, "\"0\"")
                .expectBody()
                .jsonPath("$.code").isEqualTo("ROP-001");

        admin.put().uri(BASE + "/" + created.id())
                .header(HttpHeaders.IF_MATCH, "\"" + created.version() + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("ROP-001", "Polo deportivo Plus", "150.50", "750000"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ETAG, "\"1\"")
                .expectBody()
                .jsonPath("$.name").isEqualTo("Polo deportivo Plus")
                .jsonPath("$.price").isEqualTo(150.50)
                .jsonPath("$.version").isEqualTo(1);

        admin.delete().uri(BASE + "/" + created.id())
                .exchange()
                .expectStatus().isNoContent();

        admin.delete().uri(BASE + "/" + created.id())
                .exchange()
                .expectStatus().isNotFound();
    }

    // ---------- Concurrencia optimista de punta a punta ----------

    @Test
    void secondUpdateWithTheSameVersionIsRejectedWith412() {
        ProductResponse created = admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("CON-001", "Original", "10.00", "1000"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(ProductResponse.class)
                .returnResult().getResponseBody();
        assertThat(created).isNotNull();
        String readVersion = "\"" + created.version() + "\"";

        // Dos administradores leyeron la misma versión; el primero guarda...
        admin.put().uri(BASE + "/" + created.id())
                .header(HttpHeaders.IF_MATCH, readVersion)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("CON-001", "Cambio de A", "10.00", "1000"))
                .exchange()
                .expectStatus().isOk();

        // ...y el segundo, con la versión vieja, no pisa el cambio
        admin.put().uri(BASE + "/" + created.id())
                .header(HttpHeaders.IF_MATCH, readVersion)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("CON-001", "Cambio de B", "10.00", "1000"))
                .exchange()
                .expectStatus().isEqualTo(412)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);

        admin.get().uri(BASE + "/" + created.id())
                .exchange()
                .expectBody()
                .jsonPath("$.name").isEqualTo("Cambio de A");
    }

    @Test
    void updateWithoutIfMatchReturns428() {
        admin.put().uri(BASE + "/1")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("X-001", "Sin If-Match", "10.00", "1000"))
                .exchange()
                .expectStatus().isEqualTo(428);
    }

    // ---------- Catálogo completo como Flux ----------

    @Test
    void allEndpointStreamsTheCatalogAsJsonAndNdjson() {
        admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("FLX-001", "Flux Polo", "50.00", "90000"))
                .exchange()
                .expectStatus().isCreated();

        viewer.get().uri(BASE + "/all")
                .accept(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[?(@.code == 'FLX-001')].name").isEqualTo("Flux Polo");

        viewer.get().uri(BASE + "/all")
                .accept(MediaType.APPLICATION_NDJSON)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_NDJSON);

        client.get().uri(BASE + "/all")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    // ---------- Autorización por rol ----------

    @Test
    void viewerCanReadButCannotModify() {
        viewer.get().uri(BASE)
                .exchange()
                .expectStatus().isOk();

        // USER puede consultar por id: un id inexistente da 404 (no 403)
        viewer.get().uri(BASE + "/999999")
                .exchange()
                .expectStatus().isNotFound();

        viewer.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("VIE-001", "No permitido", "10.00", "1000"))
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.detail").isEqualTo("No tiene permisos para realizar esta operación");

        viewer.put().uri(BASE + "/1")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request("VIE-001", "No permitido", "10.00", "1000"))
                .exchange()
                .expectStatus().isForbidden();

        viewer.delete().uri(BASE + "/1")
                .exchange()
                .expectStatus().isForbidden();
    }

    // ---------- Autenticación ----------

    @Test
    void expiredTokenReturns401() {
        Clock threeHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(3)), ZoneOffset.UTC);
        Authentication adminUser = UsernamePasswordAuthenticationToken.authenticated(
                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        String expired = new JwtTokenService(jwtEncoder, securityProperties, threeHoursAgo)
                .issue(adminUser)
                .map(TokenResponse::accessToken)
                .block();

        withToken(expired).get().uri(BASE)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.detail").isEqualTo("Credenciales inválidas, token ausente o expirado");
    }

    @Test
    void bodyLargerThanLimitIsRejectedWith413() {
        String huge = "{\"code\":\"BIG-01\",\"name\":\"" + "x".repeat(70_000) + "\"}";

        admin.post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(huge)
                .exchange()
                .expectStatus().isEqualTo(413)
                .expectBody()
                .jsonPath("$.status").isEqualTo(413);
    }

    @Test
    void requestWithoutTokenReturns401InStandardFormat() {
        client.get().uri(BASE)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.instance").isEqualTo(BASE)
                .jsonPath("$.errors").isArray();
    }

    @Test
    void tamperedTokenReturns401() {
        withToken(login("admin", ADMIN_PASSWORD) + "x").get().uri(BASE)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.detail").isEqualTo("Credenciales inválidas, token ausente o expirado");
    }

    @Test
    void loginWithWrongPasswordReturns401() {
        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new TokenRequest("admin", TestSecrets.random()))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401);
    }

    @Test
    void swaggerAuthorizeFormLoginIssuesATokenThatOpensTheApi() {
        OAuth2TokenResponse token = client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", "password")
                        .with("username", "admin").with("password", ADMIN_PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody(OAuth2TokenResponse.class)
                .returnResult().getResponseBody();

        assertThat(token).isNotNull();
        assertThat(token.tokenType()).isEqualTo("Bearer");
        assertThat(token.accessToken()).isNotBlank();

        withToken(token.accessToken()).get().uri(BASE)
                .exchange()
                .expectStatus().isOk();

        client.post().uri(AuthController.TOKEN_PATH)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", "password")
                        .with("username", "admin").with("password", TestSecrets.random()))
                .exchange()
                .expectStatus().isUnauthorized();
    }

    // ---------- Errores y endpoints técnicos ----------

    @Test
    void unknownRouteReturnsStandardErrorWithSecurityHeaders() {
        admin.get().uri("/api/v1/no-existe")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectHeader().valueEquals("Cache-Control", "no-store")
                .expectBody()
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.instance").isEqualTo("/api/v1/no-existe")
                .jsonPath("$.timestamp").value(timestamp ->
                        assertThat(timestamp.toString()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}.*Z"))
                .jsonPath("$.errors").isArray();
    }

    @Test
    void healthEndpointIsPublicAndDoesNotExposeDetails() {
        client.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist();
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() {
        client.get().uri("/actuator/env")
                .exchange()
                .expectStatus().isUnauthorized();

        admin.get().uri("/actuator/env")
                .exchange()
                .expectStatus().isNotFound();
    }

    // ---------- Documentación OpenAPI / Swagger ----------

    @Test
    void openApiDocumentListsTheFiveEndpointsWithJwtSecurity() {
        // springdoc genera el documento en la primera petición: en equipos cargados puede superar los 5 s por defecto
        client.mutate().responseTimeout(Duration.ofSeconds(30)).build()
                .get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.info.title").isEqualTo("Product Service · Productos de la tienda")
                // El login no se publica en Swagger: la contraseña solo se escribe en Authorize (oculta)
                .jsonPath("$.paths['/api/v1/auth/token']").doesNotExist()
                .jsonPath("$.paths['" + BASE + "'].post").exists()
                .jsonPath("$.paths['" + BASE + "'].get").exists()
                .jsonPath("$.paths['" + BASE + "/{id}'].put").exists()
                .jsonPath("$.paths['" + BASE + "/{id}'].delete").exists()
                .jsonPath("$.components.securitySchemes.bearerAuth").doesNotExist()
                .jsonPath("$.components.securitySchemes.loginForm.type").isEqualTo("oauth2")
                .jsonPath("$.components.securitySchemes.loginForm.flows.password.tokenUrl").isEqualTo(AuthController.TOKEN_PATH)
                .jsonPath("$.components.schemas.ErrorResponse").exists()
                .jsonPath("$.info.version").isEqualTo("1.0.0")
                .jsonPath("$.servers[0].url").isEqualTo("/")
                .jsonPath("$.paths['/']").doesNotExist();
    }

    @Test
    void rootRedirectsToSwaggerUiWithoutToken() {
        client.get().uri("/")
                .exchange()
                .expectStatus().isFound()
                .expectHeader().location("/swagger-ui.html");
    }

    @Test
    void swaggerUiIsAvailableWithItsOwnContentSecurityPolicy() {
        client.get().uri("/swagger-ui.html")
                .exchange()
                .expectStatus().is3xxRedirection();

        client.get().uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().value("Content-Security-Policy", csp -> assertThat(csp).contains("script-src 'self'"));
    }

    @Test
    void swaggerUiAuthorizeShowsOnlyUsernameAndPassword() {
        client.get().uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(html -> assertThat(html)
                        .contains("id=\"authorize-simple\"")
                        .contains("label[for^=\"client_id\"]")
                        .contains("label[for^=\"client_secret\"]"));

        // El comportamiento estándar de springdoc se conserva: Swagger UI sigue leyendo su configuración
        client.get().uri("/swagger-ui/swagger-initializer.js")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(js -> assertThat(js).contains("/v3/api-docs/swagger-config"));
    }
}
