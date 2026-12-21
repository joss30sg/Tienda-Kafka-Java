package com.microservice.product;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * URLs de bases H2 en memoria propias de cada prueba de integración.
 *
 * <p>Todas las pruebas corren en la misma JVM: con la URL por defecto ({@code productdb}) compartirían la base,
 * y los eventos que una deja en el outbox los publicaría otra. El nombre es estable por prueba (Spring puede
 * leer la propiedad varias veces) y único por ejecución.</p>
 */
public final class TestDatabases {

    private static final Map<String, String> URLS = new ConcurrentHashMap<>();

    private TestDatabases() {
    }

    public static String isolatedUrl(String name) {
        return URLS.computeIfAbsent(name, key -> "r2dbc:h2:mem:///" + key + "-" + UUID.randomUUID()
                + "?options=DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE");
    }
}
