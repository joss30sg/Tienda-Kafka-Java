package com.microservice.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contrato de eventos de Kafka compartido por los dos servicios ({@code contracts/events} en la raíz del repositorio).
 * Si un mensaje no cumple su esquema, la prueba falla y muestra qué campo está mal.
 */
public final class EventContract {

    public static final String PRODUCT_EVENT = "product-event.v1.schema.json";
    public static final String QUOTE_CREATED = "quote-created.v1.schema.json";

    /** Las pruebas se ejecutan desde la carpeta del servicio: el contrato está un nivel arriba. */
    private static final Path FOLDER = Path.of("..", "contracts", "events");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final JsonSchemaFactory FACTORY = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    private EventContract() {
    }

    public static JsonSchema schema(String file) {
        SchemaValidatorsConfig config = SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();
        return FACTORY.getSchema(read(FOLDER.resolve(file)), config);
    }

    /** Ejemplo del catálogo ({@code contracts/events/examples}). */
    public static String example(String file) {
        return read(FOLDER.resolve("examples").resolve(file));
    }

    public static void assertMatches(String schemaFile, String json) {
        try {
            JsonNode message = MAPPER.readTree(json);
            Set<ValidationMessage> errors = schema(schemaFile).validate(message);
            assertThat(errors).as("el mensaje no cumple %s:%n%s", schemaFile, json).isEmpty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("No se encontró el contrato " + file.toAbsolutePath().normalize(), e);
        }
    }
}
