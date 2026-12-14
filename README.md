# Tienda · Microservicios con Kafka (Java 17)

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

## Decisiones de diseño

| Problema | Solución |
|---|---|
| Guardar en la base y publicar en Kafka no es atómico: si Kafka falla después de guardar, el evento se pierde | **Transactional Outbox**: el evento se inserta en una tabla dentro de la misma transacción R2DBC que el cambio. Un relay lo publica después, en orden, y lo marca como enviado |
| Kafka entrega "al menos una vez": puede haber mensajes repetidos o reenvíos tras una caída | **Consumidor idempotente por versión**: cada evento lleva la versión del producto y solo se aplica si es mayor que la guardada |
| Un evento atrasado podría revivir un producto eliminado | La baja cuenta como una versión más y deja el producto **inactivo** (no se borra), así ningún evento anterior lo pisa |
| Orden de los eventos de un mismo producto | La **clave del mensaje es el id del producto**: todos sus eventos van a la misma partición |
| Mensajes que no se pueden procesar (JSON roto, datos faltantes) | **Dead Letter Topic**: los errores transitorios se reintentan; los mensajes inválidos van al DLT sin bloquear la partición |
| Cotizar sin depender de que product-service esté en línea | **Consistencia eventual**: quote-service usa su copia local del catálogo |
| Seguridad entre servicios | product-service emite JWT (HS256); quote-service los valida con la misma clave y emisor (OAuth2 Resource Server) |

Ambos servicios siguen **arquitectura hexagonal**: el dominio y los casos de uso no dependen de Spring ni de Kafka (se comunican por puertos).

## Regla de cotización

- Cantidad de 1 a 1000 unidades, y nunca más que el **stock** disponible.
- **Tipo de cliente**: REGULAR paga el precio de lista · FRECUENTE ×0.95 · MAYORISTA ×0.90.
- **Descuento por volumen**: **5%** desde 10 unidades y **10%** desde 50.
- Precio unitario = precio de lista × factor del cliente × (1 − descuento por volumen).

Ejemplo: audífonos de S/ 100.00, cliente FRECUENTE, 12 unidades → 100 × 0.95 × 0.95 = **S/ 90.25 por unidad**, **S/ 1,083.00 en total**.

## Ejecutar con Docker

```bash
docker compose up -d --build
docker compose logs product-service   # usuario y contraseña generados
```

1. En **http://localhost:8080** (Swagger de product-service), pide un token con `POST /api/v1/auth/token` y crea un producto.
2. En **http://localhost:8090** (Kafka UI) verás el evento en `store.products.v1`.
3. En **http://localhost:8081** (Swagger de quote-service), autoriza con el **mismo token**, revisa `GET /api/v1/catalog` y cotiza con `POST /api/v1/quotes`:
   ```json
   { "productCode": "ELE-AUD-01", "quantity": 12, "customerType": "FRECUENTE" }
   ```
4. La cotización aparece en el tópico `store.quotes.v1`.

## Pruebas

```bash
cd product-service && ./mvnw verify
cd quote-service   && ./mvnw verify
```

- **Unitarias**: casos de uso, regla de cotización e idempotencia del catálogo.
- **Integración con Kafka embebido** (sin Docker): API → outbox → Kafka en product-service; evento → catálogo → cotización → evento, versiones atrasadas, bajas, DLT y seguridad en quote-service.
- `verify` falla si la cobertura de JaCoCo baja del **70%**. El CI de GitHub Actions ejecuta lo mismo en cada cambio.

## Tecnologías

Java 17 · Spring Boot 3.5 · Spring WebFlux · R2DBC + H2 · Spring Kafka · Apache Kafka 3.9 (KRaft) · Spring Security (JWT / OAuth2 Resource Server) · springdoc OpenAPI · JUnit 5 · Mockito · Reactor Test · Kafka embebido · JaCoCo · Docker Compose · GitHub Actions
