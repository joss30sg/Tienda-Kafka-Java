package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.application.dto.Page;
import com.microservice.product.application.dto.PageQuery;
import com.microservice.product.application.dto.ProductCommand;
import com.microservice.product.application.port.in.CreateProductUseCase;
import com.microservice.product.application.port.in.DeleteProductUseCase;
import com.microservice.product.application.port.in.GetProductUseCase;
import com.microservice.product.application.port.in.ListAllProductsUseCase;
import com.microservice.product.application.port.in.ListProductsUseCase;
import com.microservice.product.application.port.in.UpdateProductUseCase;
import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.InvalidProductException;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.exception.ProductVersionConflictException;
import com.microservice.product.domain.model.Category;
import com.microservice.product.domain.model.Product;
import com.microservice.product.infrastructure.web.dto.ProductRequest;
import com.microservice.product.infrastructure.web.dto.ProductResponse;
import com.microservice.product.infrastructure.web.error.ErrorResponseFactory;
import com.microservice.product.infrastructure.web.error.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.util.List;

import static com.microservice.product.ProductFixtures.FIXED_CLOCK;
import static com.microservice.product.ProductFixtures.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Prueba unitaria del controller con WebTestClient: controller + @RestControllerAdvice reales,
 * casos de uso simulados con Mockito (sin levantar Spring completo).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProductController · WebTestClient")
class ProductControllerTest {

    private static final String BASE = ProductController.BASE_PATH;

    @Mock
    private CreateProductUseCase createProduct;
    @Mock
    private ListProductsUseCase listProducts;
    @Mock
    private ListAllProductsUseCase listAllProducts;
    @Mock
    private GetProductUseCase getProduct;
    @Mock
    private UpdateProductUseCase updateProduct;
    @Mock
    private DeleteProductUseCase deleteProduct;

    private LocalValidatorFactoryBean validator;
    private WebTestClient client;

    @BeforeEach
    void setUp() {
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        client = WebTestClient
                .bindToController(new ProductController(createProduct, listProducts, listAllProducts, getProduct,
                        updateProduct, deleteProduct))
                .controllerAdvice(new GlobalExceptionHandler(new ErrorResponseFactory(FIXED_CLOCK)))
                .validator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        validator.close();
    }

    private static ProductRequest validRequest() {
        return new ProductRequest("ELE-01", "Audífonos inalámbricos", "Sonora",
                Category.ELECTRONICA, "Bluetooth 5.3",
                new BigDecimal("45.90"), 100000);
    }

    private static Page<Product> pageOf(List<Product> content, int page, int size, long total) {
        return new Page<>(content, page, size, total);
    }

    // =====================================================================
    @Nested
    @DisplayName("POST /api/v1/products")
    class Create {

        @Test
        void returns201WithLocationAndETag() {
            when(createProduct.execute(any(ProductCommand.class)))
                    .thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos inalámbricos", 0L)));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isCreated()
                    .expectHeader().location(BASE + "/1")
                    .expectHeader().valueEquals(HttpHeaders.ETAG, "\"0\"")
                    .expectBody()
                    .jsonPath("$.id").isEqualTo(1)
                    .jsonPath("$.code").isEqualTo("ELE-01")
                    .jsonPath("$.version").isEqualTo(0);
        }

        @Test
        void mapsEveryRequestFieldToTheCommand() {
            when(createProduct.execute(any(ProductCommand.class)))
                    .thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos inalámbricos")));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isCreated();

            ArgumentCaptor<ProductCommand> captor = ArgumentCaptor.forClass(ProductCommand.class);
            verify(createProduct).execute(captor.capture());
            assertThat(captor.getValue()).isEqualTo(new ProductCommand("ELE-01", "Audífonos inalámbricos",
                    "Sonora", Category.ELECTRONICA, "Bluetooth 5.3",
                    new BigDecimal("45.90"), 100000));
        }

        @Test
        void returnsAllProductFieldsInTheResponse() {
            when(createProduct.execute(any())).thenReturn(Mono.just(product(7L, "ELE-07", "Audífonos Pro")));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isCreated()
                    .expectHeader().contentType(MediaType.APPLICATION_JSON)
                    .expectBody()
                    .jsonPath("$.id").isEqualTo(7)
                    .jsonPath("$.code").isEqualTo("ELE-07")
                    .jsonPath("$.name").isEqualTo("Audífonos Pro")
                    .jsonPath("$.brand").isEqualTo("Sonora")
                    .jsonPath("$.category").isEqualTo("ELECTRONICA")
                    .jsonPath("$.price").isEqualTo(45.90)
                    .jsonPath("$.stock").isEqualTo(120)
                    .jsonPath("$.createdAt").exists()
                    .jsonPath("$.updatedAt").exists();
        }

        @Test
        void returns400WithFieldErrorsWhenBodyIsInvalid() {
            ProductRequest invalid = new ProductRequest("", "", "", null, null, new BigDecimal("-5"), null);

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(invalid)
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(400)
                    .jsonPath("$.detail").isEqualTo("La petición contiene datos inválidos")
                    .jsonPath("$.errors.length()").isEqualTo(7);

            verifyNoInteractions(createProduct);
        }

        @Test
        void returns400WhenCategoryIsUnknown() {
            String body = """
                    {"code":"ELE-01","name":"Audífonos","brand":"Sonora","type":"MASCOTAS",
                     "price":10,"stock":1000}
                    """;

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .exchange()
                    .expectStatus().isBadRequest();

            verifyNoInteractions(createProduct);
        }

        @Test
        void returns400WhenJsonIsMalformed() {
            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{ invalid json")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("El cuerpo de la petición no es válido o está mal formado");
        }

        @Test
        void returns400WhenBodyIsMissing() {
            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .exchange()
                    .expectStatus().isBadRequest();

            verifyNoInteractions(createProduct);
        }

        @Test
        void returns415WhenContentTypeIsNotJson() {
            client.post().uri(BASE)
                    .contentType(MediaType.TEXT_PLAIN)
                    .bodyValue("texto")
                    .exchange()
                    .expectStatus().isEqualTo(415)
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(415);
        }

        @Test
        void returns400WhenDomainRuleFails() {
            when(createProduct.execute(any()))
                    .thenReturn(Mono.error(new InvalidProductException("El campo 'stock' no puede ser negativo")));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("El campo 'stock' no puede ser negativo");
        }

        @Test
        void returns409WhenCodeIsDuplicated() {
            when(createProduct.execute(any())).thenReturn(Mono.error(new DuplicateProductCodeException("ELE-01")));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(409)
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("Ya existe un producto con el código ELE-01");
        }

        @Test
        void returns409WithoutLeakingSqlWhenUniqueConstraintFails() {
            when(createProduct.execute(any()))
                    .thenReturn(Mono.error(new DuplicateKeyException("Unique index violation: UK_PRODUCTS_CODE")));

            client.post().uri(BASE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(409)
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("La operación entra en conflicto con datos existentes");
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("GET /api/v1/products (paginado)")
    class FindAll {

        @Test
        void returnsPageWithMetadata() {
            when(listProducts.execute(new PageQuery(0, 2))).thenReturn(Mono.just(pageOf(List.of(
                    product(1L, "ALI-1", "Arroz integral"),
                    product(2L, "ELE-2", "Audífonos Pro")), 0, 2, 5)));

            client.get().uri(BASE + "?page=0&size=2")
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .jsonPath("$.content.length()").isEqualTo(2)
                    .jsonPath("$.content[0].name").isEqualTo("Arroz integral")
                    .jsonPath("$.content[0].version").isEqualTo(0)
                    .jsonPath("$.page").isEqualTo(0)
                    .jsonPath("$.size").isEqualTo(2)
                    .jsonPath("$.totalElements").isEqualTo(5)
                    .jsonPath("$.totalPages").isEqualTo(3);
        }

        @Test
        void usesDefaultPageAndSizeWhenNotSent() {
            when(listProducts.execute(new PageQuery(0, 20))).thenReturn(Mono.just(pageOf(List.of(), 0, 20, 0)));

            client.get().uri(BASE).exchange().expectStatus().isOk();

            verify(listProducts).execute(new PageQuery(0, 20));
        }

        @Test
        void returnsEmptyContentWhenThereAreNoProducts() {
            when(listProducts.execute(any())).thenReturn(Mono.just(pageOf(List.of(), 0, 20, 0)));

            client.get().uri(BASE)
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .jsonPath("$.content").isEmpty()
                    .jsonPath("$.totalPages").isEqualTo(0);
        }

        @Test
        void returns400WhenPageIsNegative() {
            client.get().uri(BASE + "?page=-1")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("page: debe ser 0 o mayor");

            verifyNoInteractions(listProducts);
        }

        @Test
        void returns400WhenSizeExceedsTheMaximum() {
            client.get().uri(BASE + "?size=500")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("size: no debe superar 100");

            verifyNoInteractions(listProducts);
        }

        @Test
        void returns400NamingThePageWhenItIsNotNumeric() {
            client.get().uri(BASE + "?page=uno")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("La petición contiene datos inválidos")
                    .jsonPath("$.errors[0]").isEqualTo("page: debe ser un número entero");

            verifyNoInteractions(listProducts);
        }

        @Test
        void returns400WhenSizeIsZero() {
            client.get().uri(BASE + "?size=0")
                    .exchange()
                    .expectStatus().isBadRequest();

            verifyNoInteractions(listProducts);
        }

        @Test
        void returns500WithGenericMessageOnUnexpectedError() {
            when(listProducts.execute(any())).thenReturn(Mono.error(new IllegalStateException("db down")));

            client.get().uri(BASE)
                    .exchange()
                    .expectStatus().is5xxServerError()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("Ocurrió un error inesperado");
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("GET /api/v1/products/all (Flux)")
    class FindAllProducts {

        @Test
        void returnsEveryProductAsJsonArray() {
            when(listAllProducts.execute()).thenReturn(Flux.just(
                    product(1L, "ALI-1", "Arroz integral"),
                    product(2L, "ELE-2", "Audífonos Pro")));

            client.get().uri(BASE + "/all")
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                    .expectBody()
                    .jsonPath("$.length()").isEqualTo(2)
                    .jsonPath("$[0].code").isEqualTo("ALI-1")
                    .jsonPath("$[1].name").isEqualTo("Audífonos Pro");
        }

        @Test
        void streamsOneProductPerLineAsNdjson() {
            when(listAllProducts.execute()).thenReturn(Flux.just(
                    product(1L, "ALI-1", "Arroz integral"),
                    product(2L, "ELE-2", "Audífonos Pro")));

            Flux<String> codes = client.get().uri(BASE + "/all")
                    .accept(MediaType.APPLICATION_NDJSON)
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_NDJSON)
                    .returnResult(ProductResponse.class)
                    .getResponseBody()
                    .map(ProductResponse::code);

            StepVerifier.create(codes)
                    .expectNext("ALI-1", "ELE-2")
                    .verifyComplete();
        }

        @Test
        void returnsEmptyArrayWhenThereAreNoProducts() {
            when(listAllProducts.execute()).thenReturn(Flux.empty());

            client.get().uri(BASE + "/all")
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .json("[]");
        }

        @Test
        void returns500WithGenericMessageOnUnexpectedError() {
            when(listAllProducts.execute()).thenReturn(Flux.error(new IllegalStateException("db down")));

            client.get().uri(BASE + "/all")
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange()
                    .expectStatus().is5xxServerError()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("Ocurrió un error inesperado");
        }

        @Test
        void allIsNotTreatedAsAnId() {
            when(listAllProducts.execute()).thenReturn(Flux.empty());

            client.get().uri(BASE + "/all").exchange().expectStatus().isOk();

            verifyNoInteractions(getProduct);
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("GET /api/v1/products/{id}")
    class FindById {

        @Test
        void returns200WithETag() {
            when(getProduct.execute(4L)).thenReturn(Mono.just(product(4L, "HOG-04", "Hogar", 2L)));

            client.get().uri(BASE + "/4")
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().valueEquals(HttpHeaders.ETAG, "\"2\"")
                    .expectBody()
                    .jsonPath("$.id").isEqualTo(4)
                    .jsonPath("$.code").isEqualTo("HOG-04")
                    .jsonPath("$.version").isEqualTo(2);
        }

        @Test
        void returns404WhenProductDoesNotExist() {
            when(getProduct.execute(9L)).thenReturn(Mono.error(new ProductNotFoundException(9L)));

            client.get().uri(BASE + "/9")
                    .exchange()
                    .expectStatus().isNotFound()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("No existe un producto con id 9");
        }

        @Test
        void returns400WhenIdIsNotPositive() {
            client.get().uri(BASE + "/0")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero positivo");

            verifyNoInteractions(getProduct);
        }

        @Test
        void returns400NamingTheIdWhenItIsNotNumeric() {
            client.get().uri(BASE + "/abc")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("La petición contiene datos inválidos")
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero")
                    .jsonPath("$.instance").isEqualTo(BASE + "/abc");

            verifyNoInteractions(getProduct);
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("PUT /api/v1/products/{id} (concurrencia optimista con If-Match)")
    class Update {

        @Test
        void returns200WithNewETag() {
            when(updateProduct.execute(eq(1L), eq(0L), any(ProductCommand.class)))
                    .thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos inalámbricos", 1L)));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().valueEquals(HttpHeaders.ETAG, "\"1\"")
                    .expectBody()
                    .jsonPath("$.id").isEqualTo(1)
                    .jsonPath("$.version").isEqualTo(1);
        }

        @Test
        void passesIdVersionAndMappedCommandToTheUseCase() {
            when(updateProduct.execute(eq(3L), eq(5L), any(ProductCommand.class)))
                    .thenReturn(Mono.just(product(3L, "ELE-01", "Audífonos inalámbricos", 6L)));

            client.put().uri(BASE + "/3")
                    .header(HttpHeaders.IF_MATCH, "\"5\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isOk();

            ArgumentCaptor<ProductCommand> captor = ArgumentCaptor.forClass(ProductCommand.class);
            verify(updateProduct).execute(eq(3L), eq(5L), captor.capture());
            assertThat(captor.getValue().code()).isEqualTo("ELE-01");
            assertThat(captor.getValue().stock()).isEqualTo(100000);
        }

        @Test
        void acceptsWeakAndUnquotedIfMatch() {
            when(updateProduct.execute(eq(1L), eq(7L), any()))
                    .thenReturn(Mono.just(product(1L, "ELE-01", "Audífonos", 8L)));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "W/\"7\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isOk();

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "7")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isOk();
        }

        @Test
        void returns428WhenIfMatchIsMissing() {
            client.put().uri(BASE + "/1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(428)
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(428)
                    .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).contains("If-Match"));

            verifyNoInteractions(updateProduct);
        }

        @Test
        void returns400WhenIfMatchIsNotAVersion() {
            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"abc\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).contains("If-Match"));

            verifyNoInteractions(updateProduct);
        }

        @Test
        void returns412WhenVersionIsStale() {
            when(updateProduct.execute(eq(1L), eq(0L), any()))
                    .thenReturn(Mono.error(new ProductVersionConflictException(1L, 0L)));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(412)
                    .expectBody()
                    .jsonPath("$.title").isEqualTo("Precondition Failed");
        }

        @Test
        void returns412WithoutLeakingDetailsOnDatabaseOptimisticLock() {
            when(updateProduct.execute(eq(1L), eq(0L), any()))
                    .thenReturn(Mono.error(new OptimisticLockingFailureException("Failed to update table [products]")));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(412)
                    .expectBody()
                    .jsonPath("$.detail").value(detail -> assertThat(detail.toString()).doesNotContain("table"));
        }

        @Test
        void returns404WhenProductDoesNotExist() {
            when(updateProduct.execute(eq(9L), eq(0L), any())).thenReturn(Mono.error(new ProductNotFoundException(9L)));

            client.put().uri(BASE + "/9")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isNotFound()
                    .expectBody()
                    .jsonPath("$.instance").isEqualTo(BASE + "/9");
        }

        @Test
        void returns400WithFieldErrorsWhenBodyIsInvalid() {
            ProductRequest invalid = new ProductRequest("ELE-01", "", "Sonora", Category.ELECTRONICA,
                    null, null, 100000);

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(invalid)
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors.length()").isEqualTo(2)
                    .jsonPath("$.errors[0]").isEqualTo("name: es obligatorio")
                    .jsonPath("$.errors[1]").isEqualTo("price: es obligatorio");

            verifyNoInteractions(updateProduct);
        }

        @Test
        void returns409WhenCodeBelongsToAnotherProduct() {
            when(updateProduct.execute(eq(1L), eq(0L), any()))
                    .thenReturn(Mono.error(new DuplicateProductCodeException("ROP-02")));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isEqualTo(409)
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("Ya existe un producto con el código ROP-02");
        }

        @Test
        void returns400WhenDomainRuleFails() {
            when(updateProduct.execute(eq(1L), eq(0L), any()))
                    .thenReturn(Mono.error(new InvalidProductException("El campo 'stock' no puede ser negativo")));

            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.detail").isEqualTo("El campo 'stock' no puede ser negativo");
        }

        @Test
        void returns400WhenJsonIsMalformed() {
            client.put().uri(BASE + "/1")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{ \"code\": ")
                    .exchange()
                    .expectStatus().isBadRequest();

            verifyNoInteractions(updateProduct);
        }

        @Test
        void returns400WhenIdIsNotNumeric() {
            client.put().uri(BASE + "/abc")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero");

            verifyNoInteractions(updateProduct);
        }

        @Test
        void returns400WithDetailWhenIdIsNotPositive() {
            client.put().uri(BASE + "/-5")
                    .header(HttpHeaders.IF_MATCH, "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(validRequest())
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero positivo");

            verifyNoInteractions(updateProduct);
        }
    }

    // =====================================================================
    @Nested
    @DisplayName("DELETE /api/v1/products/{id}")
    class Delete {

        @Test
        void returns204() {
            when(deleteProduct.execute(1L)).thenReturn(Mono.empty());

            client.delete().uri(BASE + "/1")
                    .exchange()
                    .expectStatus().isNoContent()
                    .expectBody().isEmpty();
        }

        @Test
        void passesTheIdToTheUseCase() {
            when(deleteProduct.execute(42L)).thenReturn(Mono.empty());

            client.delete().uri(BASE + "/42").exchange().expectStatus().isNoContent();

            verify(deleteProduct).execute(42L);
        }

        @Test
        void returns404WhenProductDoesNotExist() {
            when(deleteProduct.execute(anyLong())).thenReturn(Mono.error(new ProductNotFoundException(3L)));

            client.delete().uri(BASE + "/3")
                    .exchange()
                    .expectStatus().isNotFound();
        }

        @Test
        void returns400WithDetailWhenIdIsNotPositive() {
            client.delete().uri(BASE + "/0")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero positivo");

            verifyNoInteractions(deleteProduct);
        }

        @Test
        void returns400WhenIdIsNotNumeric() {
            client.delete().uri(BASE + "/abc")
                    .exchange()
                    .expectStatus().isBadRequest()
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(400)
                    .jsonPath("$.detail").isEqualTo("La petición contiene datos inválidos")
                    .jsonPath("$.errors[0]").isEqualTo("id: debe ser un número entero");

            verifyNoInteractions(deleteProduct);
        }
    }

    // =====================================================================
    @Test
    @DisplayName("todos los errores siguen RFC 9457 (application/problem+json)")
    void everyErrorFollowsRfc9457() {
        when(deleteProduct.execute(anyLong())).thenReturn(Mono.error(new ProductNotFoundException(9L)));

        client.delete().uri(BASE + "/9")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("about:blank")
                .jsonPath("$.title").isEqualTo("Not Found")
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.detail").isEqualTo("No existe un producto con id 9")
                .jsonPath("$.instance").isEqualTo(BASE + "/9")
                .jsonPath("$.timestamp").exists()
                .jsonPath("$.errors").isEmpty();
    }
}
