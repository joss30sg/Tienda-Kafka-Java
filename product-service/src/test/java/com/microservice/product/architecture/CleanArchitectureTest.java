package com.microservice.product.architecture;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica la regla de dependencias de la arquitectura limpia leyendo los imports del código fuente:
 * las capas internas no pueden depender de frameworks ni de capas externas.
 */
class CleanArchitectureTest {

    private static final Path SOURCES = Path.of("src/main/java/com/microservice/product");

    @ParameterizedTest(name = "{0} no depende de: {1}")
    @CsvSource(delimiter = ';', value = {
            "domain;      org.springframework|com.microservice.product.application|com.microservice.product.infrastructure|jakarta.",
            "application; org.springframework|com.microservice.product.infrastructure|jakarta."
    })
    void innerLayersDoNotDependOnOuterLayers(String layer, String forbiddenPrefixes) throws IOException {
        List<String> forbidden = Arrays.stream(forbiddenPrefixes.split("\\|")).map(String::trim).toList();

        try (Stream<Path> files = Files.walk(SOURCES.resolve(layer))) {
            List<String> violations = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .flatMap(CleanArchitectureTest::importsOf)
                    .filter(imported -> forbidden.stream().anyMatch(imported::contains))
                    .toList();

            assertThat(violations).as("imports prohibidos en la capa %s", layer).isEmpty();
        }
    }

    private static Stream<String> importsOf(Path file) {
        try {
            return Files.readAllLines(file).stream()
                    .filter(line -> line.startsWith("import "))
                    .map(line -> file.getFileName() + " -> " + line);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
