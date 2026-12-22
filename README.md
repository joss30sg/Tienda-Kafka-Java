# Tienda · Microservicios con Kafka (Java 17)

[![CI](https://github.com/joss30sg/Tienda-Kafka-Java/actions/workflows/ci.yml/badge.svg)](https://github.com/joss30sg/Tienda-Kafka-Java/actions/workflows/ci.yml)
![Java 17](https://img.shields.io/badge/Java-17-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![Apache Kafka](https://img.shields.io/badge/Apache%20Kafka-3.9-231F20)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-4169E1)

Dos microservicios reactivos de una tienda que se comunican por eventos en **Apache Kafka**:

| Servicio | Puerto | Qué hace |
|---|---|---|
| **product-service** | 8080 | CRUD de productos (código, nombre, marca, categoría, precio y stock). Cada alta, cambio o baja publica un evento con el patrón **Transactional Outbox** |
| **quote-service** | 8081 | Mantiene un **catálogo local** con esos eventos y **cotiza compras** (precio según cantidad y tipo de cliente). Publica cada cotización creada |

```
                   store.products.v1                        store.quotes.v1
product-service ───────────────────────▶ quote-service ───────────────────────▶ (pedidos, notificaciones…)
  CRUD + outbox      (clave = id producto)   catálogo local         (clave = id cotización)
                                             + cotizaciones
                                                  │ mensajes inválidos
                                                  ▼
                                        store.products.v1.DLT
```

Todos los mensajes que viajan por Kafka, con ejemplos, están en el [catálogo de eventos](contracts/events/README.md).
Cada servicio tiene su propio README con endpoints, eventos, errores y configuración:
[product-service](product-service/README.md) · [quote-service](quote-service/README.md).

## Flujo de una cotización

```mermaid
sequenceDiagram
    participant Admin
    participant PS as product-service
    participant PDB as BD de productos y outbox
    participant K as Kafka
    participant QS as quote-service
    participant QDB as BD de catálogo, cotizaciones y outbox
    participant Cliente

    Admin->>PS: POST /api/v1/products con JWT de rol ADMIN
    PS->>PDB: guarda producto y evento CREATED en la misma transacción
    PS-->>Admin: 201 Created
    loop Relay del outbox, cada segundo
        PS->>PDB: lee eventos pendientes
        PS->>K: publica en store.products.v1, clave = id del producto
        PS->>PDB: marca como publicado
    end
    K->>QS: evento de producto
    alt versión mayor que la guardada
        QS->>QDB: actualiza el catálogo local
    else repetido o atrasado
        QS->>QS: lo descarta, idempotencia
    end
    Cliente->>QS: POST /api/v1/quotes con el mismo JWT
    QS->>QDB: lee el catálogo local
    QS->>QDB: guarda cotización y evento QUOTE_CREATED en la misma transacción
    QS-->>Cliente: 201 Created con precio unitario y total
    QS->>K: publica en store.quotes.v1 con el relay del outbox
```

## Decisiones de diseño

| Problema | Solución |
|---|---|
| Guardar en la base y publicar en Kafka no es atómico: si Kafka falla después de guardar, el evento se pierde | **Transactional Outbox**: el evento se inserta en una tabla dentro de la misma transacción R2DBC que el cambio. Un relay lo publica después, en orden, y lo marca como enviado |
| Escalar a varias copias de un servicio sin publicar dos veces el mismo evento | Cada relay **reserva** su lote con `SELECT … FOR UPDATE SKIP LOCKED`: las demás copias saltan esas filas. Probado con dos réplicas reales sobre la misma base. Los eventos publicados se borran después de 7 días |
| Kafka entrega "al menos una vez": puede haber mensajes repetidos o reenvíos tras una caída | **Consumidor idempotente por versión**: cada evento lleva la versión del producto y solo se aplica si es mayor que la guardada |
| Un evento atrasado podría revivir un producto eliminado | La baja cuenta como una versión más y deja el producto **inactivo** (no se borra), así ningún evento anterior lo pisa |
| Orden de los eventos de un mismo producto | La **clave del mensaje es el id del producto**: todos sus eventos van a la misma partición |
| Mensajes que no se pueden procesar (JSON roto, datos faltantes) | **Dead Letter Topic**: los errores transitorios se reintentan; los mensajes inválidos van al DLT sin bloquear la partición |
| Cotizar sin depender de que product-service esté en línea | **Consistencia eventual**: quote-service usa su copia local del catálogo |
| Seguridad entre servicios | product-service emite JWT (HS256); quote-service los valida con la misma clave y emisor (OAuth2 Resource Server) |
| Cada servicio debe ser dueño de sus datos | **Una base por microservicio** en PostgreSQL (`productdb` y `quotedb`): ninguno lee las tablas del otro; solo se comunican por eventos |
| Cambiar un evento sin romper al otro servicio | **Contrato de eventos**: cada mensaje de Kafka tiene un esquema JSON versionado en [`contracts/events`](contracts/events/README.md). Las pruebas validan los mensajes reales contra ese esquema, así que un cambio incompatible hace fallar el CI |

Ambos servicios siguen **arquitectura hexagonal**: el dominio y los casos de uso no dependen de Spring ni de Kafka (se comunican por puertos).

## Regla de cotización

- Cantidad de 1 a 1000 unidades, y nunca más que el **stock** disponible.
- **Tipo de cliente**: REGULAR paga el precio de lista · FRECUENTE ×0.95 · MAYORISTA ×0.90.
- **Descuento por volumen**: **5%** desde 10 unidades y **10%** desde 50.
- Precio unitario = precio de lista × factor del cliente × (1 − descuento por volumen).

Ejemplo: audífonos de S/ 100.00, cliente FRECUENTE, 12 unidades → 100 × 0.95 × 0.95 = **S/ 90.25 por unidad**, **S/ 1,083.00 en total**.

## Ejecutar con Docker

```bash
docker compose up -d --build          # Kafka, PostgreSQL, ambos servicios y Kafka UI
docker compose logs product-service   # usuario y contraseña generados
```

Todas las contraseñas (PostgreSQL, clave JWT y usuarios de la API) se generan al azar la primera vez y se guardan
en un volumen de Docker: ninguna está en el repositorio. `docker compose down -v` las borra junto con los datos.

1. En **http://localhost:8080** (Swagger de product-service), pide un token con `POST /api/v1/auth/token` y crea un producto.
2. En **http://localhost:8090** (Kafka UI) verás el evento en `store.products.v1`.
3. En **http://localhost:8081** (Swagger de quote-service), autoriza con el **mismo token**, revisa `GET /api/v1/catalog` y cotiza con `POST /api/v1/quotes`:
   ```json
   { "productCode": "ELE-AUD-01", "quantity": 12, "customerType": "FRECUENTE" }
   ```
4. La cotización aparece en el tópico `store.quotes.v1`.

## Observabilidad: ver qué pasa por dentro

Con `docker compose up` también arrancan tres herramientas para responder las preguntas de siempre cuando algo
falla o va lento:

| Herramienta | Dirección | Pregunta que responde |
|---|---|---|
| **Jaeger** (trazas) | http://localhost:16686 | ¿Por dónde pasó esta petición y cuánto tardó cada paso? |
| **Grafana** (paneles) | http://localhost:3000 | ¿Cuántas cotizaciones hay? ¿Qué tan rápido responde la API? ¿Hay errores? |
| **Logs con `traceId`** | `docker compose logs` | ¿Qué líneas de log, en los dos servicios, son de esta petición? |

**Prueba guiada (2 minutos):**

1. Crea un producto y cotízalo (pasos 1 a 3 de la sección anterior).
2. Abre **Jaeger**, elige el servicio `quote-service` y pulsa **Find Traces**. Abre la traza que tiene los dos
   servicios: verás el viaje completo en una sola línea de tiempo.
   ```
   product-service   POST /api/v1/products                ← la petición HTTP (guarda el producto y el evento)
   product-service     outbox publish store.products.v1   ← segundos después, el relay publica en Kafka
   quote-service         store.products.v1 receive        ← quote-service recibe el evento y actualiza su catálogo
   ```
3. Abre **Grafana**: el panel "Tienda" ya está cargado, con las cotizaciones por tipo de cliente, los eventos
   aplicados y descartados, las peticiones por segundo, el tiempo de respuesta y los errores.

**El detalle difícil: la traza no se corta en el outbox.** El evento no se envía a Kafka durante la petición, sino
segundos después y desde otro hilo, así que normalmente la traza se partiría en dos. Para evitarlo, el
identificador de la traza (`traceparent`, estándar W3C) se guarda junto con el evento en la tabla del outbox. Cuando
el relay lo publica, continúa esa misma traza y la pasa en las cabeceras del mensaje (ver `OutboxTracing`).

**Métricas propias** (además de las de la API y la JVM que trae Spring Boot):

| Métrica | Qué cuenta |
|---|---|
| `tienda_quotes_total` | Cotizaciones creadas, por tipo de cliente |
| `tienda_catalog_changes_total` | Eventos de producto recibidos, aplicados o descartados (repetidos o atrasados) |
| `tienda_outbox_published_total` | Eventos que el outbox ya envió a Kafka |
| `tienda_outbox_failures_total` | Veces que el outbox no pudo publicar porque Kafka no respondió (se reintenta) |

## Pruebas

```bash
cd product-service && ./mvnw verify
cd quote-service   && ./mvnw verify
```

Requiere Docker en ejecución: **Testcontainers** levanta un PostgreSQL real para las pruebas (un solo contenedor por
ejecución y una base propia para cada prueba, así no comparten datos) y lo elimina al terminar.

- **Unitarias**: casos de uso, regla de cotización e idempotencia del catálogo.
- **Capa web**: controladores, validación, errores RFC 9457 y seguridad (401, 403 y roles), con JWT simulado.
- **Persistencia y outbox** contra PostgreSQL real: repositorios, restricciones (`UNIQUE`, `CHECK`), versión optimista, upsert del catálogo, orden de publicación, reenvío cuando Kafka está caído, limpieza de eventos antiguos y **dos réplicas del relay a la vez sin publicar duplicados**.
- **Integración con Kafka embebido y PostgreSQL**: API → outbox → Kafka en product-service; evento → catálogo → cotización → evento, versiones atrasadas, bajas, DLT y seguridad en quote-service.
- **De punta a punta en el CI**: levanta todo con Docker Compose, crea un producto por la API y comprueba que llega por Kafka y se cotiza con el precio correcto. Después verifica la observabilidad: una traza en Jaeger que cruza los dos servicios pasando por el outbox, las métricas en Prometheus, el panel de Grafana y los logs con `traceId`.
- **Contrato de eventos**: los mensajes reales que publica cada servicio se validan contra su esquema JSON, y el consumidor debe aceptar los ejemplos del catálogo. El CI imprime en su registro los mensajes leídos de Kafka.
- **Trazas**: con un OpenTelemetry real en memoria, se comprueba que la traza continúa a través del outbox; en la integración, que el mensaje de Kafka lleva el mismo `traceId` que la petición HTTP.
- **Arquitectura**: en ambos servicios, una prueba falla si el dominio o los casos de uso importan Spring o la infraestructura.
- **Cobertura con JaCoCo**, misma política en ambos servicios: `verify` falla si todo el servicio baja del **80%** o los casos de uso del **90%**, en líneas, instrucciones y ramas. El CI de GitHub Actions ejecuta lo mismo en cada cambio.

| Servicio | Tests | Cobertura (líneas · instrucciones · ramas) |
|---|---|---|
| product-service | 203 | 100% · 100% · 100% |
| quote-service | 84 | 100% · 100% · 100% |

Cada servicio genera `target/site/jacoco/cumplimiento-cobertura.html` con los mínimos frente a la cobertura real.

## Tecnologías

Java 17 · Spring Boot 3.5 · Spring WebFlux · R2DBC + PostgreSQL 17 · Testcontainers · Spring Kafka · Micrometer + OpenTelemetry · Jaeger · Prometheus · Grafana · Apache Kafka 3.9 (KRaft) · Spring Security (JWT / OAuth2 Resource Server) · springdoc OpenAPI · JUnit 5 · Mockito · Reactor Test · Kafka embebido · JaCoCo · Docker Compose · GitHub Actions
