# quote-service

Microservicio reactivo que **cotiza compras** de productos de la tienda. No consulta a product-service en cada
pedido: mantiene un **catálogo local** alimentado por los eventos de Kafka (consistencia eventual) y publica cada
cotización creada como evento.

Stack: Java 17 · Spring Boot 3.5 · WebFlux · R2DBC + PostgreSQL 17 · Spring Kafka · Spring Security (OAuth2 Resource
Server, JWT) · springdoc OpenAPI · JUnit 5 · Mockito · Reactor Test · Kafka embebido · JaCoCo.

## Contenido

1. [Inicio rápido](#1-inicio-rápido)
2. [Ejecutar sin Docker](#2-ejecutar-sin-docker)
3. [Endpoints](#3-endpoints)
4. [Eventos](#4-eventos)
5. [Regla de cotización](#5-regla-de-cotización)
6. [Errores](#6-errores)
7. [Arquitectura y decisiones](#7-arquitectura-y-decisiones)
8. [Tests y cobertura](#8-tests-y-cobertura)
9. [Configuración](#9-configuración)

## 1. Inicio rápido

```bash
docker compose up -d --build        # desde la raíz del repositorio: Kafka, ambos servicios y Kafka UI
docker compose logs product-service # usuario y contraseña para pedir el token
```

1. Pide un token en product-service: `POST http://localhost:8080/api/v1/auth/token`.
2. Crea un producto en product-service. En unos segundos aparece en el catálogo de este servicio.
3. Abre http://localhost:8081 (Swagger UI), pulsa **Authorize**, pega el token y cotiza.

## 2. Ejecutar sin Docker

Requiere Java 17 o superior, Kafka en `localhost:9092` y PostgreSQL en `localhost:5432`. Lo más simple es levantar
ambos con Docker (`docker compose up -d kafka postgres`, desde la raíz) y usar la contraseña que se generó.
Usa la **misma** `APP_JWT_SECRET` que product-service: este servicio no emite tokens, solo los valida.

```bash
export DB_PASSWORD="$(docker compose exec postgres cat /secrets/db_password)"
export APP_JWT_SECRET="<la misma clave que product-service>"
cd quote-service
./mvnw spring-boot:run              # Windows: .\mvnw.cmd spring-boot:run
```

Sin `APP_JWT_SECRET` (mínimo 32 caracteres) la aplicación no arranca, a propósito.

## 3. Endpoints

Todos los endpoints de negocio exigen un JWT con rol `USER` o `ADMIN`.

| Método | Ruta | Descripción | Respuestas |
|---|---|---|---|
| `GET` | `/api/v1/catalog` | Productos activos que se pueden cotizar (copia local) | 200 · 401 · 403 |
| `POST` | `/api/v1/quotes` | Cotiza un producto según cantidad y tipo de cliente | 201 (+ `Location`) · 400 · 401 · 403 · 404 |
| `GET` | `/api/v1/quotes/{id}` | Consulta una cotización | 200 · 401 · 403 · 404 |
| `GET` | `/actuator/health` | Estado del servicio (público) | 200 |
| `GET` | `/` | Redirige a Swagger UI (público) | 302 |

```bash
curl -X POST http://localhost:8081/api/v1/quotes \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"productCode":"ELE-AUD-01","quantity":12,"customerType":"FRECUENTE"}'
```

```json
{
  "id": "5f0c…", "productCode": "ELE-AUD-01", "productName": "Audífonos inalámbricos", "brand": "Sonora",
  "category": "ELECTRONICA", "quantity": 12, "customerType": "FRECUENTE",
  "listPrice": 100.00, "unitPrice": 90.25, "total": 1083.00,
  "requestedBy": "admin", "createdAt": "2026-12-14T10:00:00"
}
```

El usuario de la cotización (`requestedBy`) sale del token, no del cuerpo de la petición.

## 4. Eventos

El detalle de cada mensaje (esquema JSON, cabeceras, ejemplos y reglas para cambiarlo sin romper a nadie) está en el
[catálogo de eventos](../contracts/events/README.md). Resumen:

| Tópico | Dirección | Clave | Contenido |
|---|---|---|---|
| `store.products.v1` | Consume | id del producto | `CREATED`, `UPDATED` o `DELETED` con los datos y la versión del producto |
| `store.products.v1.DLT` | Publica | la original | Mensajes que no se pudieron procesar, con la causa en las cabeceras |
| `store.quotes.v1` | Publica (outbox) | id de la cotización | `QuoteCreatedEvent`, con cabeceras `eventType` y `eventId` |

```json
{
  "eventId": "9b1e…", "quoteId": "5f0c…", "productId": 1, "productCode": "ELE-AUD-01",
  "category": "ELECTRONICA", "quantity": 12, "customerType": "FRECUENTE",
  "unitPrice": 90.25, "total": 1083.00, "requestedBy": "admin", "occurredAt": "2026-12-14T10:00:00"
}
```

## 5. Regla de cotización

- Cantidad de 1 a 1000 unidades, y nunca más que el stock disponible.
- Tipo de cliente: `REGULAR` paga el precio de lista, `FRECUENTE` ×0.95 y `MAYORISTA` ×0.90.
- Descuento por volumen: 5% desde 10 unidades y 10% desde 50.
- Precio unitario = precio de lista × factor del cliente × (1 − descuento por volumen), redondeado a 2 decimales.

Ejemplo: S/ 100.00, cliente `FRECUENTE`, 12 unidades → 100 × 0.95 × 0.95 = **S/ 90.25** por unidad,
**S/ 1,083.00** en total. La regla vive en el dominio (`PriceCalculator`), sin dependencias de Spring.

## 6. Errores

Todas las respuestas de error, incluidas 401 y 403, usan el formato **RFC 9457**
(`application/problem+json`), igual que product-service:

```json
{
  "type": "about:blank", "title": "Bad Request", "status": 400,
  "detail": "Datos de la cotización inválidos", "instance": "/api/v1/quotes",
  "timestamp": "2026-12-14T15:00:00Z",
  "errors": ["customerType: no debe ser nulo", "quantity: debe ser menor que o igual a 1000"]
}
```

| Situación | Código |
|---|---|
| Campos inválidos o JSON mal formado | 400 |
| Cantidad fuera de rango o stock insuficiente | 400 |
| Sin token, token inválido o expirado | 401 |
| Token sin rol `USER` ni `ADMIN` | 403 |
| Producto inexistente o eliminado · cotización inexistente | 404 |
| Otra regla de negocio sin código propio | 422 |
| Error inesperado (mensaje genérico; el detalle queda en el log) | 500 |

Un error de negocio nuevo (`DomainException`) responde 422 sin modificar el manejador de errores. Solo hay que
registrarlo en `GlobalExceptionHandler` si necesita otro código.

## 7. Arquitectura y decisiones

Arquitectura hexagonal: el dominio y los casos de uso no dependen de Spring, Kafka ni Jackson. Se comunican con la
infraestructura por puertos, y `CleanArchitectureTest` falla si alguien rompe esa regla.

```
domain/          modelo (Quote, CatalogProduct, PriceCalculator), eventos, excepciones y puertos
application/     casos de uso (crear y consultar cotización, listar catálogo, aplicar cambio de producto)
infrastructure/  web (controladores, errores), messaging (Kafka, outbox), persistence (R2DBC), security, config
```

| Problema | Solución |
|---|---|
| Kafka entrega "al menos una vez": puede repetir mensajes | Cada cambio se aplica solo si su **versión** es mayor que la guardada. Procesar dos veces el mismo evento no altera el catálogo |
| Un evento atrasado podría revivir un producto eliminado | La baja deja el producto **inactivo** con su versión, en lugar de borrarlo |
| Orden de los eventos de un producto | La clave del mensaje es el id del producto: todos sus eventos van a la misma partición |
| Mensajes que no se pueden procesar | Los errores transitorios se reintentan con espera fija. El JSON roto o los datos faltantes van directo al **DLT**, sin bloquear la partición |
| Guardar la cotización y publicar el evento no es atómico | **Transactional Outbox**: el evento se guarda en `quote_outbox` en la misma transacción. Un relay lo publica después, en orden, y lo marca como enviado |
| Cotizar aunque product-service esté caído | **Consistencia eventual**: se usa el catálogo local |
| Seguir una petición de un servicio a otro aunque el evento pase por el outbox | **Trazas con OpenTelemetry**: el `traceparent` se guarda con el evento y el relay continúa la traza al publicarlo (`OutboxTracing`). Se ven en Jaeger, junto con métricas en Grafana; ver [Observabilidad](../README.md#observabilidad-ver-qué-pasa-por-dentro) |

**Sobre las llamadas bloqueantes.** El listener de Kafka y el relay del outbox usan `.block()` con un tiempo
límite. Es intencional: corren en hilos propios de Spring Kafka y del planificador, no en el event loop de Netty,
y así el offset solo se confirma después de aplicar el cambio.

**Varias copias del servicio.** El relay funciona con varias réplicas a la vez. Cada pasada "reserva" su lote con
`SELECT … FOR UPDATE SKIP LOCKED` dentro de una transacción: las demás réplicas saltan esas filas y toman otras, así
ningún evento se publica dos veces. Con varias réplicas, dos eventos de un mismo producto podrían salir en otro
orden, pero no importa: el consumidor solo aplica versiones más nuevas. Los eventos ya publicados se borran del
outbox después de 7 días (`app.messaging.relay.retention`). `OutboxRelayTest` y `QuoteOutboxTest` lo comprueban con
dos réplicas reales sobre la misma base PostgreSQL.

## 8. Tests y cobertura

```bash
cd quote-service
./mvnw verify   # 84 tests; falla el build si la cobertura no alcanza los mínimos
```

`verify` exige, en líneas, instrucciones y ramas, la misma política que product-service:

| Ámbito | Mínimo | Propiedad del `pom.xml` |
|---|---|---|
| Todo el servicio | 80% | `jacoco.minimum` |
| Casos de uso (`application.usecase`) | 90% | `jacoco.service.minimum` |

Los tests no necesitan variables de entorno, pero sí Docker en ejecución: Testcontainers levanta un PostgreSQL real
(una base propia por prueba) y lo elimina al terminar. Cobertura actual: 100% de líneas, instrucciones y ramas.
Reportes en `target/site/jacoco/`: `index.html` (detalle por clase) y `cumplimiento-cobertura.html` (los dos
mínimos frente a la cobertura real; el mismo resumen sale en la consola).

| Qué se prueba | Cómo |
|---|---|
| Regla de cotización e idempotencia del catálogo | JUnit 5 + Mockito + `StepVerifier` |
| Controladores, validación, errores RFC 9457 y seguridad | `@WebFluxTest` con JWT simulado (`WebLayerTest`) |
| Validación de eventos de Kafka | `ProductEventsListenerTest`: eventos incompletos y JSON roto van al DLT |
| Repositorios y outbox | PostgreSQL real (Testcontainers) con el esquema del servicio; Kafka simulado para probar caídas y reenvíos |
| Flujo completo | Kafka embebido: evento → catálogo → cotización → evento publicado, DLT y seguridad |
| Arquitectura | `CleanArchitectureTest`: dominio y aplicación sin dependencias de frameworks |

## 9. Configuración

| Variable | Por defecto | Uso |
|---|---|---|
| `APP_JWT_SECRET` | — (obligatoria) | Clave HS256 compartida con product-service |
| `APP_JWT_ISSUER` | `product-service` | Emisor esperado en el token |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `quotedb` | Conexión a PostgreSQL |
| `DB_USERNAME` | `tienda` | Usuario de PostgreSQL |
| `DB_PASSWORD` o `DB_PASSWORD_FILE` | — (obligatoria) | Contraseña de PostgreSQL, en texto o en un archivo |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Brokers de Kafka |
| `APP_CONSUMER_GROUP` | `quote-service` | Grupo de consumidores |
| `APP_PRODUCTS_TOPIC` | `store.products.v1` | Tópico de eventos de productos |
| `APP_PRODUCTS_DLT_TOPIC` | `store.products.v1.DLT` | Dead Letter Topic |
| `APP_QUOTES_TOPIC` | `store.quotes.v1` | Tópico de cotizaciones |
| `APP_OUTBOX_RELAY_ENABLED` | `true` | Activa el relay del outbox |
| `APP_DOCS_ENABLED` | `true` | Swagger UI y OpenAPI |

En Docker, `quote-service` lee del volumen de secretos la contraseña de PostgreSQL (la genera `secrets-init`) y la
clave JWT (la genera product-service en su primer arranque), así que no hay que configurarlas a mano.
