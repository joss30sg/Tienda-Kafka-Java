package com.microservice.product.infrastructure.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Documentación OpenAPI 3 (Swagger UI en /swagger-ui.html, JSON en /v3/api-docs).
 * El botón "Authorize" muestra un único formulario (usuario y contraseña oculta, flujo OAuth2 "password"):
 * Swagger UI obtiene el token JWT y lo envía en cada petición, sin copiarlo ni pegarlo.
 * <p>
 * El servidor se declara con URL relativa ("/") para que "Try it out" funcione igual en local,
 * en Docker o detrás de un proxy, sin depender del host o puerto.
 */
@Configuration
public class OpenApiConfiguration {

    /** Botón Authorize con usuario y contraseña (OAuth2 "password"): Swagger UI obtiene el token solo. */
    public static final String LOGIN_FORM = "loginForm";
    static final String TOKEN_URL = "/api/v1/auth/token";
    public static final String TAG_PRODUCTS = "Productos";

    @Bean
    public OpenAPI productServiceOpenApi(@Value("${app.version:1.0.0}") String version) {
        return new OpenAPI()
                .info(new Info()
                        .title("Product Service · Productos de la tienda")
                        .version(version)
                        .description("""
                                Microservicio reactivo (Spring WebFlux + R2DBC + PostgreSQL) para gestionar el catálogo de \
                                productos de una tienda.

                                **Cómo probar los endpoints protegidos (3 pasos):**
                                1. Pulsa **Authorize** (arriba a la derecha).
                                2. Escribe `username` y `password` (la contraseña se muestra oculta) y pulsa \
                                **Authorize** → **Close**.
                                3. Despliega cualquier endpoint y pulsa **Execute**: el token se envía solo.

                                La contraseña nunca se muestra en texto. El token dura 30 minutos: si un endpoint \
                                responde `401`, pulsa **Authorize → Logout** y vuelve a iniciar sesión. Al recargar la \
                                página hay que volver a autorizar.

                                Para Postman o cURL, el token se obtiene con `POST /api/v1/auth/token` (ver README).

                                **Roles:** `ADMIN` crea, actualiza y elimina; `USER` solo consulta.

                                **Concurrencia optimista:** el `PUT` exige la cabecera `If-Match` con la versión \
                                (`ETag` del `GET` o campo `version`). Si cambió, responde `412`.

                                Todos los errores usan el formato `ErrorResponse` (RFC 9457, `application/problem+json`).""")
                        .contact(new Contact().name("Equipo Product Service"))
                        .license(new License().name("Uso interno")))
                .servers(List.of(new Server().url("/").description("Servidor actual")))
                .tags(List.of(
                        new Tag().name(TAG_PRODUCTS)
                                .description("CRUD del catálogo de productos de la tienda")))
                .components(new Components()
                        .addSecuritySchemes(LOGIN_FORM, new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("Usuario y contraseña (la contraseña no se muestra). "
                                        + "Swagger UI obtiene el token JWT automáticamente.")
                                .flows(new OAuthFlows().password(new OAuthFlow()
                                        .tokenUrl(TOKEN_URL)
                                        .scopes(new Scopes())))));
    }
}
