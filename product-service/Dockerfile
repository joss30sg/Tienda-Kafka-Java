# syntax=docker/dockerfile:1
#
# Imagen del microservicio product-service (Java 17 · Spring Boot 3.5 · WebFlux).
#
#   docker build -t product-service:1.0.0 .                         # compila + ejecuta los tests
#   docker build --build-arg SKIP_TESTS=true -t product-service:1.0.0 .
#   docker run --rm -p 8080:8080 -v product-secrets:/app/secrets product-service:1.0.0
#
# No requiere Java ni Maven en el equipo: todo se compila dentro de la etapa "build".

# ---------- Etapa 1: compilación y pruebas ----------
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace

# Dependencias en caché (BuildKit): solo se descargan de nuevo si cambia el pom.xml
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -ntp dependency:go-offline

COPY config ./config
COPY src ./src
# --build-arg SKIP_TESTS=true para omitir las pruebas al construir la imagen
ARG SKIP_TESTS=false
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package -DskipTests=${SKIP_TESTS}

# Extrae el jar en capas (dependencias / loader / aplicación) para que las capas de Docker
# que no cambian se reutilicen entre versiones
RUN java -Djarmode=tools -jar target/product-service.jar extract --layers --launcher --destination /extracted

# ---------- Etapa 2: imagen de ejecución ----------
FROM eclipse-temurin:17-jre-alpine

ARG VERSION=1.0.0
LABEL org.opencontainers.image.title="product-service" \
      org.opencontainers.image.description="Microservicio reactivo CRUD de productos de una tienda" \
      org.opencontainers.image.version="${VERSION}"

WORKDIR /app

# Usuario sin privilegios con UID/GID fijos; carpetas de datos (H2) y secretos generados
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app \
    && mkdir -p /app/data /app/secrets && chown -R app:app /app

COPY --from=build --chown=app:app /extracted/dependencies/ ./
COPY --from=build --chown=app:app /extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /extracted/application/ ./

COPY --chown=app:app docker/entrypoint.sh /app/entrypoint.sh
# Normaliza finales de línea (por si el repo se clonó en Windows con CRLF)
RUN sed -i 's/\r$//' /app/entrypoint.sh && chmod 0555 /app/entrypoint.sh

USER app

# Perfil de memoria bajo: heap = 50% del límite del contenedor, GC serie (menos hilos y memoria),
# pilas de 512 KB y salida inmediata ante OutOfMemory (Docker lo reinicia).
# Swagger UI activo por defecto en la imagen; APP_DOCS_ENABLED=false para ocultarlo.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=50.0 -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError" \
    SPRING_PROFILES_ACTIVE=docker \
    APP_DOCS_ENABLED=true \
    APP_SECRETS_DIR=/app/secrets

VOLUME ["/app/data", "/app/secrets"]
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8080/actuator/health/readiness | grep -q UP || exit 1

ENTRYPOINT ["/app/entrypoint.sh"]
