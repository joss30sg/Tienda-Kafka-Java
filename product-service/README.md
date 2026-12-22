# product-service

Microservicio reactivo para el catálogo de productos de una tienda (electrónica, ropa, deportes, hogar, juguetes y
alimentos). CRUD con `Mono`/`Flux` sobre Spring WebFlux y persistencia no bloqueante con R2DBC + PostgreSQL.

Stack: Java 17 · Spring Boot 3.5 · WebFlux · Spring Data R2DBC · PostgreSQL 17 · JUnit 5 · Mockito ·
Testcontainers · JaCoCo · Docker / Docker Compose. Como extra, la API está protegida con JWT (roles `ADMIN` y `USER`).

## Contenido

1. [Inicio rápido](#1-inicio-rápido)
2. [Compilar y ejecutar con Docker](#2-compilar-y-ejecutar-con-docker)
3. [Ejecutar sin Docker](#3-ejecutar-sin-docker)
4. [Tests y reporte de cobertura](#4-tests-y-reporte-de-cobertura)
5. [Endpoints](#5-endpoints)
6. [Ejemplos de consumo (cURL y Postman)](#6-ejemplos-de-consumo-curl-y-postman)
7. [Arquitectura y decisiones](#7-arquitectura-y-decisiones)
8. [Dónde está cada requisito](#8-dónde-está-cada-requisito)

## 1. Inicio rápido

```bash
docker compose up -d --build        # desde la raíz del repositorio
docker compose logs product-service # usuario y contraseña generados en el primer arranque
```

Luego abre http://localhost:8080 (redirige a Swagger UI).

## 2. Compilar y ejecutar con Docker

No hace falta tener Java ni Maven: la imagen se compila dentro de Docker (multi-etapa) y la imagen final usa
`eclipse-temurin:17-jre-alpine` con un usuario sin privilegios. Las pruebas no corren dentro de `docker build`
porque necesitan Docker para levantar PostgreSQL: se ejecutan con `./mvnw verify` y en el CI.

```bash
# Desde la raíz del repositorio: construye las imágenes y levanta PostgreSQL, Kafka y los servicios
docker compose up -d --build

docker compose ps                   # STATUS debe pasar a "healthy"
docker compose logs product-service # credenciales del primer arranque
docker compose down                 # detener (los datos quedan en el volumen)
docker compose down -v              # detener y borrar datos y credenciales
```

**Credenciales.** El repositorio no guarda ninguna contraseña. La primera vez se generan valores aleatorios en
el volumen `secrets`: la contraseña de PostgreSQL (servicio `secrets-init`) y la clave JWT y los usuarios de la
API (este contenedor, que además los muestra en el log). Se reutilizan en cada reinicio.

Sin Compose: `docker build -t product-service:1.1.0 product-service` (necesita un PostgreSQL: `DB_HOST`,
`DB_PASSWORD`).

## 3. Ejecutar sin Docker

Requiere Java 17 o superior (Maven viene con el wrapper) y PostgreSQL. Lo más simple es levantar solo la base
con Docker y usar la contraseña que se generó:

```bash
docker compose up -d postgres       # desde la raíz del repositorio
export DB_PASSWORD="$(docker compose exec postgres cat /secrets/db_password)"
export APP_JWT_SECRET="$(openssl rand -hex 32)"
export APP_ADMIN_PASSWORD="<contraseña>" APP_VIEWER_PASSWORD="<contraseña>"
cd product-service
./mvnw spring-boot:run              # Windows: .\mvnw.cmd spring-boot:run
```

Sin `APP_JWT_SECRET` y las contraseñas la aplicación no arranca, a propósito.

## 4. Tests y reporte de cobertura

```bash
cd product-service
./mvnw test     # 199 tests + reporte JaCoCo
./mvnw verify   # además falla el build si la cobertura no alcanza los mínimos
```

`verify` exige, en líneas, instrucciones y ramas, la misma política en ambos servicios:

| Ámbito | Mínimo | Propiedad del `pom.xml` |
|---|---|---|
| Todo el servicio | 80 % | `jacoco.minimum` |
| Casos de uso (`application.usecase`) | 90 % | `jacoco.service.minimum` |

Los tests no necesitan variables de entorno, pero sí Docker en ejecución: Testcontainers levanta un PostgreSQL
real (una base propia por prueba) y lo elimina al terminar. El reporte queda en `product-service/target/site/jacoco/`:

- `index.html`: cobertura por paquete y clase.
- `cumplimiento-cobertura.html`: los dos mínimos frente a la cobertura real. El mismo resumen sale en la consola.

Resultado actual: 100 % de líneas, instrucciones y ramas en todo el servicio.

| Qué se prueba | Cómo |
|---|---|
| Servicios (lógica de negocio) | JUnit 5 + Mockito + `StepVerifier`, 6 clases |
| Controladores | `WebTestClient`: códigos HTTP, JSON, validaciones y errores |
| Persistencia | Repositorio contra PostgreSQL real con Testcontainers (orden, `UNIQUE`, `CHECK`, versión) |
| Integración | Aplicación completa con seguridad y base de datos |
| Arquitectura | `CleanArchitectureTest`: dominio y aplicación no dependen de Spring |

## 5. Endpoints

| Método | Ruta | Rol | Respuesta |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | público | `200` con el token JWT |
| `POST` | `/api/v1/products` | ADMIN | `201` + `Location` + `ETag` |
| `GET` | `/api/v1/products?page=0&size=20` | USER, ADMIN | `200` página (`Mono`) |
| `GET` | `/api/v1/products/all` | USER, ADMIN | `200` catálogo completo (`Flux`, JSON o NDJSON) |
| `GET` | `/api/v1/products/{id}` | USER, ADMIN | `200` + `ETag` |
| `PUT` | `/api/v1/products/{id}` | ADMIN | `200`; exige la cabecera `If-Match` con la versión |
| `DELETE` | `/api/v1/products/{id}` | ADMIN | `204` |

Cuerpo de `POST` y `PUT`:

```json
{
  "code": "ELE-AUD-01",
  "name": "Audífonos inalámbricos",
  "brand": "Sonora",
  "category": "ELECTRONICA",
  "description": "Bluetooth 5.3, 30 horas de batería",
  "price": 149.90,
  "stock": 120
}
```

`code` es único (3 a 30 caracteres), `category` es una de `ELECTRONICA`, `ROPA`, `DEPORTES`, `HOGAR`, `JUGUETES` o
`ALIMENTOS`, el precio debe ser mayor que cero y el stock no puede ser negativo.

Los errores usan el formato RFC 9457 (`application/problem+json`): `400` datos inválidos, `401` sin token,
`403` rol sin permiso, `404` no existe, `409` código repetido, `412` versión desactualizada y `428` falta
`If-Match`.

## 6. Ejemplos de consumo (cURL y Postman)

### cURL

```bash
BASE=http://localhost:8080

# Login: devuelve el token
TOKEN=$(curl -s -X POST $BASE/api/v1/auth/token -H "Content-Type: application/json" \
  -d "{\"username\":\"admin\",\"password\":\"$APP_ADMIN_PASSWORD\"}" | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')

# Crear
curl -i -X POST $BASE/api/v1/products \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"code":"ELE-AUD-01","name":"Audífonos inalámbricos","brand":"Sonora","category":"ELECTRONICA","price":149.90,"stock":120}'
# HTTP/1.1 201 Created · Location: /api/v1/products/1 · ETag: "0"

# Listar (paginado) y listar todo como flujo
curl "$BASE/api/v1/products?page=0&size=10" -H "Authorization: Bearer $TOKEN"
curl "$BASE/api/v1/products/all" -H "Authorization: Bearer $TOKEN" -H "Accept: application/x-ndjson"

# Consultar
curl -i $BASE/api/v1/products/1 -H "Authorization: Bearer $TOKEN"

# Actualizar con la versión leída (si otro la cambió antes, responde 412)
curl -i -X PUT $BASE/api/v1/products/1 \
  -H "Authorization: Bearer $TOKEN" -H 'If-Match: "0"' -H "Content-Type: application/json" \
  -d '{"code":"ELE-AUD-01","name":"Audífonos inalámbricos Pro","brand":"Sonora","category":"ELECTRONICA","price":179.90,"stock":80}'

# Eliminar
curl -i -X DELETE $BASE/api/v1/products/1 -H "Authorization: Bearer $TOKEN"
# HTTP/1.1 204 No Content
```

En Windows PowerShell usa `curl.exe` o Git Bash.

### Postman

En `docs/postman/` están la colección (20 peticiones con pruebas automáticas) y los entornos `local` y
`codespaces`. Importa la colección y un entorno, completa `adminPassword` y `viewerPassword`, y ejecuta
**Run collection**. Cubre el CRUD completo y los errores 400, 401, 403, 404, 409, 412 y 428.

### Swagger UI

En http://localhost:8080 pulsa **Authorize**, escribe usuario y contraseña, y luego **Execute** en cualquier
endpoint: Swagger obtiene y envía el token solo. Pegar la URL de la API en el navegador da `401`, porque así
no se envía el token.

## 7. Arquitectura y decisiones

Arquitectura hexagonal en tres capas; las dependencias apuntan hacia el dominio:

```
domain          modelo Product (record), reglas, excepciones, puerto ProductRepositoryPort
application     un caso de uso por operación (crear, listar, listar todo, consultar, actualizar, eliminar)
infrastructure  controladores WebFlux, adaptador R2DBC, seguridad JWT, Swagger y manejo de errores
```

- **Reactivo de punta a punta:** `Mono`/`Flux` desde el controlador hasta R2DBC, sin `.block()`.
- **Errores:** un `@RestControllerAdvice` traduce las excepciones a RFC 9457 con el código HTTP correcto.
- **Persistencia:** `schema.sql` se ejecuta al iniciar con `ConnectionFactoryInitializer`; la tabla tiene
  `UNIQUE(code)`, `CHECK(price > 0 AND stock >= 0)` y una columna `version`.
- **Concurrencia optimista:** el `PUT` exige `If-Match` con la versión; si cambió, responde `412`.
- **Eventos en Kafka:** cada alta, cambio o baja guarda un evento en la tabla `product_outbox` dentro de la
  misma transacción; `OutboxRelay` lo publica después en `store.products.v1` (clave = id del producto). Si Kafka
  no está disponible, el servicio sigue funcionando y los eventos se envían cuando vuelve.
- **Observabilidad:** trazas con OpenTelemetry (en Jaeger), métricas para Prometheus y Grafana, y logs con
  `traceId`. El `traceparent` de cada petición se guarda con su evento en el outbox, así la traza sigue cuando
  el relay lo publica en Kafka. Ver [Observabilidad](../README.md#observabilidad-ver-qué-pasa-por-dentro).
- **SOLID:** casos de uso pequeños con una sola responsabilidad, dependencias hacia interfaces (puertos) y
  ensamblado en `BeanConfiguration`.

Decisiones que cambiaría en producción: Flyway para las migraciones, un proveedor
de identidad (Keycloak, Azure AD) en lugar del login propio, y rate limiting en un API Gateway.

## 8. Dónde está cada requisito

Rutas dentro de `product-service/src/main/java/com/microservice/product/` salvo que se indique otra.

| Requisito | Dónde |
|---|---|
| Java 17, Spring Boot 3.x, dependencias | `product-service/pom.xml` |
| Records | `domain/model/Product.java`, `infrastructure/web/dto/` |
| CRUD con `Mono` y `Flux` | `infrastructure/web/controller/ProductController.java` |
| Manejo de errores | `infrastructure/web/error/GlobalExceptionHandler.java`, `ErrorResponseFactory.java` |
| Lambdas, Streams, Optional | `application/usecase/`, `domain/model/Product.java`, `ErrorResponseFactory.java` |
| Configuración R2DBC | `infrastructure/config/R2dbcConfiguration.java`, `src/main/resources/application.yml` |
| `schema.sql` | `src/main/resources/schema.sql` |
| Tests de servicios (Mockito) | `src/test/java/.../application/usecase/` |
| Tests de controladores (WebTestClient) | `ProductControllerTest.java`, `AuthControllerTest.java`, `ProductCrudIntegrationTest.java` |
| Cobertura JaCoCo (80 % servicio · 90 % casos de uso) | `jacoco-maven-plugin` en `product-service/pom.xml` |
| Dockerfile | `product-service/Dockerfile`, `product-service/docker/entrypoint.sh` |
| Docker Compose | `docker-compose.yml` (raíz) |
| Arquitectura limpia | `src/test/java/.../architecture/CleanArchitectureTest.java` |
