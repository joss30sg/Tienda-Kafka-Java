package com.microservice.product.infrastructure.config;

import com.microservice.product.infrastructure.persistence.ProductR2dbcRepository;
import io.r2dbc.spi.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.data.r2dbc.repository.config.EnableR2dbcRepositories;
import org.springframework.r2dbc.connection.init.ConnectionFactoryInitializer;
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator;

/**
 * Configuración explícita de R2DBC.
 * <ul>
 *   <li>La URL, las credenciales y el pool ({@code spring.r2dbc.*}) se definen en application.yml;
 *       Spring Boot crea un {@code ConnectionPool} no bloqueante sobre el driver r2dbc-postgresql.</li>
 *   <li>Los repositorios reactivos se limitan al paquete de persistencia.</li>
 *   <li>El esquema se inicializa de forma reactiva al arrancar.</li>
 * </ul>
 */
@Configuration
@EnableR2dbcRepositories(basePackageClasses = ProductR2dbcRepository.class)
public class R2dbcConfiguration {

    @Bean
    public ConnectionFactoryInitializer databaseInitializer(
            ConnectionFactory connectionFactory,
            @Value("${app.r2dbc.schema-location}") Resource schema) {
        ConnectionFactoryInitializer initializer = new ConnectionFactoryInitializer();
        initializer.setConnectionFactory(connectionFactory);
        initializer.setDatabasePopulator(new ResourceDatabasePopulator(schema));
        return initializer;
    }
}
