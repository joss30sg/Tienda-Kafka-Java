package com.microservice.product.infrastructure.config;

import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webflux.ui.SwaggerIndexPageTransformer;
import org.springdoc.webflux.ui.SwaggerWelcomeCommon;
import org.springframework.core.io.Resource;
import org.springframework.web.reactive.resource.ResourceTransformerChain;
import org.springframework.web.reactive.resource.TransformedResource;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Simplifica el cuadro <b>Authorize</b> de Swagger UI: deja solo usuario, contraseña y el botón.
 * <p>
 * Swagger UI muestra para el flujo OAuth2 "password" campos que este servicio no usa
 * ({@code client_id}, {@code client_secret}, la ubicación de las credenciales del cliente, la URL del token
 * y un texto sobre <i>scopes</i>). Este transformador conserva el comportamiento estándar de springdoc
 * y solo agrega a {@code index.html} una hoja de estilos que oculta esos elementos.
 */
public class SimpleAuthorizeIndexTransformer extends SwaggerIndexPageTransformer {

    static final String STYLE_ID = "authorize-simple";
    static final String STYLE = """
            <style id="%s">
              /* Authorize: solo usuario, contraseña y botón */
              .dialog-ux .scope-def,
              .dialog-ux .auth-container p.flow,
              .dialog-ux .auth-container p:has(> code),
              .dialog-ux .auth-container .wrapper:has(> label[for="password_type"]),
              .dialog-ux .auth-container .wrapper:has(> label[for^="client_id"]),
              .dialog-ux .auth-container .wrapper:has(> label[for^="client_secret"]) { display: none !important; }
            </style>
            """.formatted(STYLE_ID);

    public SimpleAuthorizeIndexTransformer(SwaggerUiConfigProperties swaggerUiConfig,
                                           SwaggerUiOAuthProperties swaggerUiOAuthProperties,
                                           SwaggerWelcomeCommon swaggerWelcomeCommon,
                                           ObjectMapperProvider objectMapperProvider) {
        super(swaggerUiConfig, swaggerUiOAuthProperties, swaggerWelcomeCommon, objectMapperProvider);
    }

    @Override
    public Mono<Resource> transform(ServerWebExchange exchange, Resource resource, ResourceTransformerChain chain) {
        return super.transform(exchange, resource, chain)
                .flatMap(transformed -> isIndexPage(transformed)
                        ? Mono.fromCallable(() -> withStyle(transformed))
                        : Mono.just(transformed));
    }

    private static boolean isIndexPage(Resource resource) {
        return Optional.ofNullable(resource.getFilename()).filter("index.html"::equals).isPresent();
    }

    private static Resource withStyle(Resource index) throws IOException {
        String html = index.getContentAsString(StandardCharsets.UTF_8);
        return new TransformedResource(index, html.replace("</head>", STYLE + "</head>").getBytes(StandardCharsets.UTF_8));
    }
}
