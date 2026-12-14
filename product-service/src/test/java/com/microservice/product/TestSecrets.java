package com.microservice.product;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Genera secretos aleatorios en cada ejecución de las pruebas:
 * así no existe ninguna clave ni contraseña escrita en el repositorio.
 */
public final class TestSecrets {

    private static final SecureRandom RANDOM = new SecureRandom();

    private TestSecrets() {
    }

    /** Cadena hexadecimal aleatoria de 64 caracteres (256 bits), válida como clave HS256. */
    public static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
