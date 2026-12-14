package com.microservice.product.infrastructure.web.controller;

import com.microservice.product.application.dto.PageQuery;
import com.microservice.product.application.port.in.CreateProductUseCase;
import com.microservice.product.application.port.in.DeleteProductUseCase;
import com.microservice.product.application.port.in.GetProductUseCase;
import com.microservice.product.application.port.in.ListAllProductsUseCase;
import com.microservice.product.application.port.in.ListProductsUseCase;
import com.microservice.product.application.port.in.UpdateProductUseCase;
import com.microservice.product.infrastructure.config.OpenApiConfiguration;
import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import com.microservice.product.infrastructure.web.dto.PageResponse;
import com.microservice.product.infrastructure.web.dto.ProductRequest;
import com.microservice.product.infrastructure.web.dto.ProductResponse;
import com.microservice.product.infrastructure.web.mapper.ProductWebMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;

/**
 * Endpoints del CRUD de productos. Solo traduce HTTP a casos de uso; las reglas de negocio
 * están en la capa de aplicación y los errores los resuelve {@code GlobalExceptionHandler}.
 */
@RestController
@RequestMapping(path = ProductController.BASE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = OpenApiConfiguration.TAG_PRODUCTS)
@SecurityRequirement(name = OpenApiConfiguration.LOGIN_FORM)
@ApiResponse(responseCode = "401", description = "Sin token, token inválido o expirado",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "500", description = "Error inesperado (mensaje genérico)",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
public class ProductController {

    public static final String BASE_PATH = "/api/v1/products";
    static final int MAX_PAGE_SIZE = 100;
    private static final String INVALID_ID = "debe ser un número entero positivo";

    private final CreateProductUseCase createProduct;
    private final ListProductsUseCase listProducts;
    private final ListAllProductsUseCase listAllProducts;
    private final GetProductUseCase getProduct;
    private final UpdateProductUseCase updateProduct;
    private final DeleteProductUseCase deleteProduct;

    public ProductController(CreateProductUseCase createProduct,
                             ListProductsUseCase listProducts,
                             ListAllProductsUseCase listAllProducts,
                             GetProductUseCase getProduct,
                             UpdateProductUseCase updateProduct,
                             DeleteProductUseCase deleteProduct) {
        this.createProduct = createProduct;
        this.listProducts = listProducts;
        this.listAllProducts = listAllProducts;
        this.getProduct = getProduct;
        this.updateProduct = updateProduct;
        this.deleteProduct = deleteProduct;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Crear un producto", description = "Requiere rol **ADMIN**. "
            + "El código se guarda en mayúsculas y debe ser único. El precio debe ser mayor que cero y el stock no puede ser negativo.")
    @ApiResponse(responseCode = "201", description = "Producto creado",
            headers = {@Header(name = HttpHeaders.LOCATION, description = "URL del producto creado"),
                    @Header(name = HttpHeaders.ETAG, description = "Versión actual, p. ej. \"0\"")})
    @ApiResponse(responseCode = "400", description = "Datos inválidos o regla de negocio incumplida",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "El rol no permite crear productos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Ya existe un producto con ese código",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public Mono<ResponseEntity<ProductResponse>> create(@Valid @RequestBody Mono<ProductRequest> request) {
        return request
                .map(ProductWebMapper::toCommand)
                .flatMap(createProduct::execute)
                .map(ProductWebMapper::toResponse)
                .map(product -> ResponseEntity
                        .created(URI.create(BASE_PATH + "/" + product.id()))
                        .eTag(ETags.of(product.version()))
                        .body(product));
    }

    @GetMapping
    @Operation(summary = "Listar los productos (paginado)",
            description = "Requiere rol **USER** o **ADMIN**. Ordenados por nombre y luego por id. "
                    + "Página por defecto: `page=0&size=20`; tamaño máximo 100.")
    @ApiResponse(responseCode = "200", description = "Página de productos")
    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public Mono<PageResponse<ProductResponse>> findAll(
            @Parameter(description = "Número de página (empieza en 0)", example = "0")
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "debe ser 0 o mayor") int page,
            @Parameter(description = "Elementos por página (1 a 100)", example = "20")
            @RequestParam(defaultValue = "20")
            @Min(value = 1, message = "debe ser al menos 1")
            @Max(value = MAX_PAGE_SIZE, message = "no debe superar " + MAX_PAGE_SIZE) int size) {
        return listProducts.execute(new PageQuery(page, size))
                .map(ProductWebMapper::toResponse);
    }

    @GetMapping(path = "/all", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_NDJSON_VALUE})
    @Operation(summary = "Listar todos los productos como flujo (Flux)",
            description = "Requiere rol **USER** o **ADMIN**. Devuelve el catálogo completo ordenado por nombre y luego "
                    + "por id. Con `Accept: application/json` responde un arreglo JSON; con "
                    + "`Accept: application/x-ndjson` emite un producto por línea a medida que la base los entrega.")
    @ApiResponse(responseCode = "200", description = "Productos del catálogo")
    public Flux<ProductResponse> findAllProducts() {
        return listAllProducts.execute()
                .map(ProductWebMapper::toResponse);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar un producto",
            description = "Requiere rol **USER** o **ADMIN**. La cabecera `ETag` trae la versión para usarla en el PUT.")
    @ApiResponse(responseCode = "200", description = "Producto encontrado",
            headers = @Header(name = HttpHeaders.ETAG, description = "Versión actual, p. ej. \"0\""))
    @ApiResponse(responseCode = "400", description = "Id inválido",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No existe un producto con ese id",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public Mono<ResponseEntity<ProductResponse>> findById(
            @Parameter(description = "Id del producto", example = "1")
            @PathVariable @Positive(message = INVALID_ID) Long id) {
        return getProduct.execute(id)
                .map(ProductWebMapper::toResponse)
                .map(product -> ResponseEntity.ok().eTag(ETags.of(product.version())).body(product));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Actualizar un producto",
            description = "Requiere rol **ADMIN** y la cabecera **If-Match** con la versión leída (ETag del GET "
                    + "o campo `version`). Si otro usuario lo modificó antes, responde **412** y no se pierden cambios.")
    @ApiResponse(responseCode = "200", description = "Producto actualizado",
            headers = @Header(name = HttpHeaders.ETAG, description = "Nueva versión, p. ej. \"1\""))
    @ApiResponse(responseCode = "400", description = "Datos, id o If-Match inválidos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "El rol no permite actualizar productos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No existe un producto con ese id",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "El código ya pertenece a otro producto",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "412", description = "La versión enviada en If-Match ya no es la actual",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "428", description = "Falta la cabecera If-Match",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public Mono<ResponseEntity<ProductResponse>> update(
            @Parameter(description = "Id del producto", example = "1")
            @PathVariable @Positive(message = INVALID_ID) Long id,
            @Parameter(in = ParameterIn.HEADER, description = "Versión leída del producto (ETag)", example = "\"0\"")
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody Mono<ProductRequest> request) {
        return ETags.expectedVersion(ifMatch)
                .zipWith(request.map(ProductWebMapper::toCommand))
                .flatMap(versionAndCommand -> updateProduct.execute(id, versionAndCommand.getT1(), versionAndCommand.getT2()))
                .map(ProductWebMapper::toResponse)
                .map(product -> ResponseEntity.ok().eTag(ETags.of(product.version())).body(product));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Eliminar un producto", description = "Requiere rol **ADMIN**.")
    @ApiResponse(responseCode = "204", description = "Producto eliminado")
    @ApiResponse(responseCode = "400", description = "Id inválido",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "El rol no permite eliminar productos",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No existe un producto con ese id",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public Mono<Void> delete(
            @Parameter(description = "Id del producto", example = "1")
            @PathVariable @Positive(message = INVALID_ID) Long id) {
        return deleteProduct.execute(id);
    }
}
