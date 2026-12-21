# Imagen de quote-service: compila con Maven y ejecuta con un JRE mínimo y usuario sin privilegios.
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -ntp dependency:go-offline
COPY src ./src
# Las pruebas necesitan Docker (Testcontainers): corren con ./mvnw verify y en el CI, no dentro de docker build
ARG SKIP_TESTS=true
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package -DskipTests=${SKIP_TESTS}
RUN java -Djarmode=tools -jar target/quote-service.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:17-jre-alpine
ARG VERSION=1.0.0
LABEL org.opencontainers.image.title="quote-service" \
      org.opencontainers.image.description="Cotizaciones de compras alimentadas por eventos de Kafka" \
      org.opencontainers.image.version="${VERSION}"
WORKDIR /app
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app \
    && chown -R app:app /app
COPY --from=build --chown=app:app /extracted/dependencies/ ./
COPY --from=build --chown=app:app /extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /extracted/application/ ./
COPY --chown=app:app docker/entrypoint.sh /app/entrypoint.sh
RUN sed -i 's/\r$//' /app/entrypoint.sh && chmod 0555 /app/entrypoint.sh
USER app
ENV JAVA_OPTS="-XX:MaxRAMPercentage=50.0 -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError" \
    SPRING_PROFILES_ACTIVE=docker
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=5 \
    CMD wget -qO- http://localhost:8081/actuator/health/readiness | grep -q UP || exit 1
ENTRYPOINT ["/app/entrypoint.sh"]
