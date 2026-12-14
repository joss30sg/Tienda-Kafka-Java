package com.microservice.product.infrastructure.config;

import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webflux.ui.SwaggerIndexTransformer;
import org.springdoc.webflux.ui.SwaggerWelcomeCommon;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Personalización de Swagger UI. Solo se activa si la documentación está habilitada
 * ({@code springdoc.swagger-ui.enabled}); springdoc usa este transformador en lugar del suyo.
 */
@Configuration
@ConditionalOnProperty(name = "springdoc.swagger-ui.enabled", havingValue = "true", matchIfMissing = true)
public class SwaggerUiConfiguration {

    @Bean
    public SwaggerIndexTransformer indexPageTransformer(SwaggerUiConfigProperties swaggerUiConfig,
                                                        SwaggerUiOAuthProperties swaggerUiOAuthProperties,
                                                        SwaggerWelcomeCommon swaggerWelcomeCommon,
                                                        ObjectMapperProvider objectMapperProvider) {
        return new SimpleAuthorizeIndexTransformer(swaggerUiConfig, swaggerUiOAuthProperties,
                swaggerWelcomeCommon, objectMapperProvider);
    }
}
