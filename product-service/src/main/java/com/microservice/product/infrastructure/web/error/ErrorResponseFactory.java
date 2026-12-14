package com.microservice.product.infrastructure.web.error;

import com.microservice.product.domain.exception.DuplicateProductCodeException;
import com.microservice.product.domain.exception.InvalidProductException;
import com.microservice.product.domain.exception.ProductNotFoundException;
import com.microservice.product.domain.exception.ProductVersionConflictException;
import com.microservice.product.infrastructure.web.dto.ErrorResponse;
import com.microservice.product.infrastructure.web.exception.InvalidIfMatchException;
import com.microservice.product.infrastructure.web.exception.PreconditionRequiredException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Único punto que traduce cualquier excepción a un {@link ErrorResponse} (RFC 9457 · Problem Details).
 * Lo usan {@link GlobalExceptionHandler} (@RestControllerAdvice), el manejador global
 * de WebFlux y Spring Security, así todas las respuestas de error tienen el mismo formato.
 * <p>
 * Todo es declarativo: para soportar un error nuevo basta con registrarlo en las tablas (abierto/cerrado).
 * Los errores 5xx, de base de datos y de autenticación nunca exponen detalles internos (OWASP A05).
 */
@Component
public class ErrorResponseFactory {

    static final String GENERIC_ERROR = "Ocurrió un error inesperado";
    static final String INVALID_REQUEST = "La petición contiene datos inválidos";
    static final String MALFORMED_BODY = "El cuerpo de la petición no es válido o está mal formado";
    static final String DATA_CONFLICT = "La operación entra en conflicto con datos existentes";
    static final String CONCURRENT_MODIFICATION =
            "El producto fue modificado por otra operación. Consulte la versión actual y vuelva a intentarlo";
    static final String UNAUTHENTICATED = "Credenciales inválidas, token ausente o expirado";
    static final String FORBIDDEN = "No tiene permisos para realizar esta operación";

    private static final Logger log = LoggerFactory.getLogger(ErrorResponseFactory.class);

    private static final Map<Class<? extends Throwable>, HttpStatus> STATUS_BY_ERROR = Map.of(
            ProductNotFoundException.class, HttpStatus.NOT_FOUND,
            DuplicateProductCodeException.class, HttpStatus.CONFLICT,
            DataIntegrityViolationException.class, HttpStatus.CONFLICT,
            InvalidProductException.class, HttpStatus.BAD_REQUEST,
            InvalidIfMatchException.class, HttpStatus.BAD_REQUEST,
            ProductVersionConflictException.class, HttpStatus.PRECONDITION_FAILED,
            OptimisticLockingFailureException.class, HttpStatus.PRECONDITION_FAILED,
            PreconditionRequiredException.class, HttpStatus.PRECONDITION_REQUIRED,
            AuthenticationException.class, HttpStatus.UNAUTHORIZED,
            AccessDeniedException.class, HttpStatus.FORBIDDEN);

    /**
     * Mensajes fijos para errores cuyo texto original podría filtrar detalles internos.
     * Es una lista ordenada: gana la primera coincidencia (las validaciones son subclases
     * de {@link ServerWebInputException}, por eso van antes).
     */
    private static final List<Map.Entry<Class<? extends Throwable>, String>> SAFE_MESSAGE_BY_ERROR = List.of(
            Map.entry(WebExchangeBindException.class, INVALID_REQUEST),
            Map.entry(HandlerMethodValidationException.class, INVALID_REQUEST),
            Map.entry(ServerWebInputException.class, MALFORMED_BODY),
            Map.entry(DataIntegrityViolationException.class, DATA_CONFLICT),
            Map.entry(OptimisticLockingFailureException.class, CONCURRENT_MODIFICATION),
            Map.entry(AuthenticationException.class, UNAUTHENTICATED),
            Map.entry(AccessDeniedException.class, FORBIDDEN));

    private static final Set<Class<?>> INTEGER_TYPES = Set.of(Long.class, Integer.class, Short.class, Byte.class);

    /** Los 5xx se registran como ERROR (con traza); el resto, como DEBUG. */
    private static final Map<HttpStatus.Series, Level> LOG_LEVEL_BY_SERIES = Map.of(
            HttpStatus.Series.SERVER_ERROR, Level.ERROR);

    private final Clock clock;

    public ErrorResponseFactory(Clock clock) {
        this.clock = clock;
    }

    public ErrorResponse create(Throwable error, String method, String path) {
        HttpStatus status = resolveStatus(error);
        String safePath = sanitize(path);
        log.atLevel(LOG_LEVEL_BY_SERIES.getOrDefault(status.series(), Level.DEBUG))
                .setCause(error)
                .log("{} {} -> {}", method, safePath, status.value());
        return new ErrorResponse(
                ErrorResponse.DEFAULT_TYPE,
                status.getReasonPhrase(),
                status.value(),
                resolveMessage(error, status),
                safePath,
                Instant.now(clock),
                resolveDetails(error));
    }

    HttpStatus resolveStatus(Throwable error) {
        return STATUS_BY_ERROR.entrySet().stream()
                .filter(entry -> entry.getKey().isInstance(error))
                .map(Map.Entry::getValue)
                .findFirst()
                .or(() -> Optional.of(error)
                        .filter(ResponseStatusException.class::isInstance)
                        .map(ResponseStatusException.class::cast)
                        .map(ex -> HttpStatus.resolve(ex.getStatusCode().value())))
                .orElse(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Elige el texto del error, en este orden: mensaje genérico para los 5xx, mensajes fijos para errores
     * que podrían filtrar detalles internos, la frase estándar del estado HTTP y, por último, el mensaje
     * de la excepción de dominio.
     */
    private String resolveMessage(Throwable error, HttpStatus status) {
        return Optional.of(status)
                .filter(HttpStatus::is5xxServerError)
                .map(serverError -> GENERIC_ERROR)
                .or(() -> parameterTypeMismatch(error).map(mismatch -> INVALID_REQUEST))
                .or(() -> SAFE_MESSAGE_BY_ERROR.stream()
                        .filter(entry -> entry.getKey().isInstance(error))
                        .map(Map.Entry::getValue)
                        .findFirst())
                .or(() -> Optional.of(error)
                        .filter(ResponseStatusException.class::isInstance)
                        .map(statusError -> status.getReasonPhrase()))
                .orElseGet(error::getMessage);
    }

    /**
     * Detalle campo a campo de las validaciones del cuerpo (@Valid), de los parámetros (@Positive, @Min...)
     * y de los parámetros de la URL con un tipo incorrecto (p. ej. {@code /products/abc}).
     */
    private List<String> resolveDetails(Throwable error) {
        return Stream.of(bodyViolations(error), parameterViolations(error), typeMismatchViolations(error))
                .flatMap(violations -> violations)
                .sorted()
                .toList();
    }

    /**
     * Un parámetro de la ruta o de la consulta que no se pudo convertir a su tipo
     * (p. ej. {@code GET /products/abc} o {@code ?page=uno}). No es un problema del cuerpo.
     */
    private static Optional<ServerWebInputException> parameterTypeMismatch(Throwable error) {
        return Optional.of(error)
                .filter(ServerWebInputException.class::isInstance)
                .map(ServerWebInputException.class::cast)
                .filter(input -> input.getCause() instanceof TypeMismatchException)
                .filter(input -> input.getMethodParameter() != null);
    }

    private static Stream<String> typeMismatchViolations(Throwable error) {
        return parameterTypeMismatch(error).stream()
                .map(input -> input.getMethodParameter().getParameterName() + ": "
                        + expectedFormat(((TypeMismatchException) input.getCause()).getRequiredType()));
    }

    /** Mensaje según el tipo esperado; nunca repite el valor recibido (evita reflejar datos del usuario). */
    static String expectedFormat(Class<?> requiredType) {
        return Optional.ofNullable(requiredType)
                .map(ClassUtils::resolvePrimitiveIfNecessary)
                .filter(INTEGER_TYPES::contains)
                .map(integer -> "debe ser un número entero")
                .orElse("tiene un formato inválido");
    }

    private static Stream<String> bodyViolations(Throwable error) {
        return Optional.of(error)
                .filter(WebExchangeBindException.class::isInstance)
                .map(WebExchangeBindException.class::cast)
                .stream()
                .flatMap(ex -> ex.getFieldErrors().stream())
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage());
    }

    private static Stream<String> parameterViolations(Throwable error) {
        return Optional.of(error)
                .filter(HandlerMethodValidationException.class::isInstance)
                .map(HandlerMethodValidationException.class::cast)
                .stream()
                .flatMap(ex -> ex.getParameterValidationResults().stream())
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(MessageSourceResolvable::getDefaultMessage)
                        .map(message -> result.getMethodParameter().getParameterName() + ": " + message));
    }

    /** Evita inyección de líneas en logs (OWASP A09) y respuestas excesivas. */
    static String sanitize(String value) {
        return Optional.ofNullable(value)
                .map(text -> text.replaceAll("[\\r\\n\\t]", "_"))
                .map(text -> text.substring(0, Math.min(text.length(), 200)))
                .orElse("");
    }
}
