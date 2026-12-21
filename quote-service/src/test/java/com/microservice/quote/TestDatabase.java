package com.microservice.quote;

import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator;
import org.springframework.r2dbc.core.DatabaseClient;

import java.util.UUID;

/** Base H2 en memoria, nueva y con el esquema real del servicio, para probar los adaptadores R2DBC sin Spring. */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static DatabaseClient create() {
        ConnectionFactory factory = ConnectionFactories.get(
                "r2dbc:h2:mem:///test-" + UUID.randomUUID() + "?options=DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).populate(factory).block();
        return DatabaseClient.create(factory);
    }
}
