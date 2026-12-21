package com.microservice.product;

import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PostgreSQL real para las pruebas, en Docker (Testcontainers).
 *
 * <p>Se arranca <b>un solo contenedor</b> por ejecución y cada prueba que lo pide recibe <b>su propia base</b>.
 * Así las pruebas son rápidas y no comparten datos: los eventos que una deja en el outbox no los ve otra.
 * Testcontainers elimina el contenedor al terminar.</p>
 */
public final class PostgresTestDatabase {

    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"));
    private static final Map<String, Database> BY_NAME = new ConcurrentHashMap<>();

    static {
        POSTGRES.start();
    }

    private PostgresTestDatabase() {
    }

    /** Base con nombre estable: Spring puede leer las propiedades varias veces y debe obtener siempre la misma. */
    public static Database named(String name) {
        return BY_NAME.computeIfAbsent(name, PostgresTestDatabase::create);
    }

    /** Base nueva y vacía, con el esquema del servicio ya creado. */
    public static Database freshWithSchema(String prefix) {
        Database database = create(prefix);
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).populate(database.connectionFactory()).block();
        return database;
    }

    private static Database create(String prefix) {
        String name = (prefix + "_" + UUID.randomUUID().toString().replace("-", "")).toLowerCase(Locale.ROOT);
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo crear la base de prueba " + name, e);
        }
        String url = "r2dbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + name;
        return new Database(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    /** Datos de conexión de una base de prueba. */
    public record Database(String r2dbcUrl, String username, String password) {

        /** Apunta la aplicación de Spring a esta base. */
        public void register(DynamicPropertyRegistry registry) {
            registry.add("spring.r2dbc.url", this::r2dbcUrl);
            registry.add("spring.r2dbc.username", this::username);
            registry.add("spring.r2dbc.password", this::password);
        }

        public ConnectionFactory connectionFactory() {
            return ConnectionFactories.get(r2dbcUrl.replace("r2dbc:postgresql://",
                    "r2dbc:postgresql://" + username + ":" + password + "@"));
        }

        public DatabaseClient client() {
            return DatabaseClient.create(connectionFactory());
        }
    }
}
