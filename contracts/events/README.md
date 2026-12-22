# Catálogo de eventos de Kafka

Estos son **todos los mensajes** que viajan por Kafka entre los servicios. Este documento y sus esquemas JSON son el
**contrato**: lo que un servicio publica y lo que el otro puede esperar. Las pruebas de ambos servicios lo verifican,
así que si alguien cambia un evento sin actualizar el contrato, el CI falla.

| Tópico | Mensaje | Publica | Consume | Clave | Esquema |
|---|---|---|---|---|---|
| `store.products.v1` | Cambio de producto (`CREATED`, `UPDATED`, `DELETED`) | product-service | quote-service | id del producto | [product-event.v1](product-event.v1.schema.json) |
| `store.quotes.v1` | Cotización creada (`QUOTE_CREATED`) | quote-service | otros servicios (pedidos, notificaciones…) | id de la cotización | [quote-created.v1](quote-created.v1.schema.json) |
| `store.products.v1.DLT` | Mensaje de producto que no se pudo procesar | quote-service | una persona, para revisarlo | la original | El mensaje original sin cambios |

## Cabeceras

Todos los mensajes de `store.products.v1` y `store.quotes.v1` llevan estas cabeceras:

| Cabecera | Ejemplo | Para qué sirve |
|---|---|---|
| `eventType` | `CREATED`, `UPDATED`, `DELETED`, `QUOTE_CREATED` | Saber qué es el mensaje sin leer el contenido |
| `eventId` | `3f1c2a6e-8d4b-…` | Identificar el evento (es el mismo `eventId` del contenido) |
| `traceparent` | `00-6c75e22e…-de66abc2…-01` | Continuar la traza de la petición que lo originó (estándar W3C; ver Jaeger) |

## 1. Cambio de producto · `store.products.v1`

Cada alta, cambio o baja de un producto en product-service. La **clave es el id del producto**, así todos los eventos
de un mismo producto llegan en orden. El campo `version` sube en cada cambio: quote-service solo aplica un evento si
su versión es mayor que la que ya tiene, por eso procesar dos veces el mismo mensaje no altera nada.

```json
{
  "eventId": "3f1c2a6e-8d4b-4c3e-9a51-6b2f0e7d1c88",
  "type": "CREATED",
  "productId": 1,
  "code": "ELE-AUD-01",
  "name": "Audífonos inalámbricos",
  "brand": "Sonora",
  "category": "ELECTRONICA",
  "price": 100.00,
  "stock": 40,
  "version": 0,
  "occurredAt": "2026-12-14T10:00:00"
}
```

Una secuencia completa de un mismo producto (archivos en [`examples/`](examples)):

| Orden | `type` | `version` | Qué hace quote-service |
|---|---|---|---|
| 1 | `CREATED` | 0 | Lo agrega a su catálogo |
| 2 | `UPDATED` | 1 | Actualiza precio, stock y nombre |
| 3 | `DELETED` | 2 | Lo marca como inactivo: ya no se puede cotizar |
| — | `UPDATED` | 1 (repetido o atrasado) | Lo descarta: ya tiene la versión 2 |

La baja cuenta como **una versión más** y no borra el producto del catálogo: así ningún evento atrasado puede
"revivirlo".

## 2. Cotización creada · `store.quotes.v1`

Cada cotización que crea quote-service. La **clave es el id de la cotización**. Se publica con el mismo outbox que en
product-service, así que nunca se pierde aunque Kafka esté caído en ese momento.

```json
{
  "eventId": "5b8e2d14-9c3a-4f6b-a1e7-0d4c8b2f6a93",
  "quoteId": "e4a1c7b2-3d5f-4a8e-9b6c-2f1d7e3a5c80",
  "productId": 1,
  "productCode": "ELE-AUD-01",
  "category": "ELECTRONICA",
  "quantity": 12,
  "customerType": "FRECUENTE",
  "unitPrice": 90.25,
  "total": 1083.00,
  "requestedBy": "admin",
  "occurredAt": "2026-12-14T10:05:00"
}
```

## 3. Mensajes inválidos · `store.products.v1.DLT`

Si a quote-service le llega un mensaje que no puede procesar (JSON roto o sin los datos obligatorios), **no lo
reintenta ni detiene la partición**: lo envía tal cual a este tópico para revisarlo. Kafka agrega cabeceras con la
causa: `kafka_dlt-exception-cause-fqcn` (la causa real, p. ej. `JsonParseException`), `kafka_dlt-exception-message`
(detalle) y `kafka_dlt-original-topic`. A propósito **no** lleva el stack trace de Java: expondría clases internas y
haría pesado cada mensaje; la traza completa queda en el log del servicio. Los errores
transitorios, como la base ocupada, sí se reintentan antes de llegar aquí.

## Reglas para cambiar un evento

| Cambio | ¿Se puede? | Cómo |
|---|---|---|
| Agregar un campo opcional | ✅ Sí | Agrégalo al esquema; los consumidores ignoran campos que no conocen |
| Agregar un valor a un `enum` (p. ej. una categoría) | ⚠️ Con cuidado | Primero actualiza a los consumidores para que lo acepten, después a quien publica |
| Quitar, renombrar o cambiar el tipo de un campo | ❌ No en `v1` | Crea `v2` en un tópico nuevo (`store.products.v2`) y publica en ambos mientras migran los consumidores |

## Cómo se prueba

| Prueba | Qué garantiza |
|---|---|
| `EventContractTest` (en ambos servicios) | Los esquemas son válidos y los ejemplos de esta carpeta los cumplen |
| `OutboxKafkaIntegrationTest` (product-service) | Los mensajes **reales** que publica product-service cumplen `product-event.v1` |
| `QuoteServiceKafkaIntegrationTest` (quote-service) | Los mensajes **reales** que publica quote-service cumplen `quote-created.v1` |
| `ProductEventsListenerTest` (quote-service) | El consumidor acepta los ejemplos del contrato: alta, cambio y baja |
| CI de punta a punta | Imprime en el registro los mensajes reales leídos de Kafka, incluido uno enviado al DLT |
