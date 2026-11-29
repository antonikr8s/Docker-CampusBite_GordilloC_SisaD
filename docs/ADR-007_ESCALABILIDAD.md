# ADR-007: Qué servicios se pueden escalar y cuáles no

**Estado:** Implementado

**Fecha:** 2026-11-28

## Contexto

El enunciado pide que la API REST se ejecute con al menos dos réplicas. En la Práctica 02, todos los servicios guardan su estado en memoria (`ConcurrentHashMap`), y cada uno se comunica con un mecanismo distinto. Para decidir qué se puede escalar, revisamos dónde vive el estado de cada servicio y cómo lo llaman los demás.

## Decisión

Solo **Pedidos** se escala (`PEDIDOS_REPLICAS=2`), y únicamente después de guardar sus pedidos en PostgreSQL ([ADR-005](ADR-005_PEDIDOS_SQL.md)). Los demás servicios se ejecutan con una sola instancia.

| Servicio | Mecanismo | Estado | ¿Se puede escalar tal como está? |
|---|---|---|---|
| Pedidos | REST (navegador) y RMI (Cocina → Pedidos) | Pedidos e `Idempotency-Key` | **Sí, con PostgreSQL.** En memoria, no: cada réplica tiene sus propios pedidos. |
| Pagos y Facturación | RMI | Pagos por pedido en memoria | **No.** La idempotencia del cobro vive en la memoria de una instancia; otra instancia cobraría otra vez. |
| Administración | RMI | Ventas por pedido en memoria | **No.** Las estadísticas quedarían repartidas entre instancias. |
| Cocina | RMI y HTTP (navegador) | Pedidos en preparación en memoria | **No.** Un pedido enviado a una instancia no existe en la otra. |
| Notificaciones | RMI y WebSocket | Sesiones WebSocket abiertas en memoria | **No.** Cocina avisa a una instancia por RMI, y el navegador puede estar conectado a la otra. |

## Otras opciones

| Opción | Por qué no se usa |
|---|---|
| Escalar Pedidos sin base de datos | Probado: genera 404, cobros duplicados y pedidos que no llegan a `LISTO` (ver Evidencia). |
| Sesiones fijas en el proxy (sticky sessions) | Resuelve las consultas del navegador, pero no las llamadas RMI de Cocina a Pedidos ni los reintentos que caen en otra réplica. |
| Escalar también Notificaciones con un broker | El enunciado solo pide escalar la API REST, y REST, RMI y WebSocket ya cumplen el flujo. |

## Consecuencias

**A favor:** las dos réplicas de Pedidos comparten pedidos y claves de idempotencia, así que cualquier réplica puede atender una consulta, un reintento o el aviso `LISTO` de Cocina.

**Límite:** Pagos, Administración, Cocina y Notificaciones siguen siendo una sola instancia con estado en memoria. Si uno se reinicia, pierde su estado, aunque Docker lo levanta de nuevo (`restart: unless-stopped`). Lo comprobamos con Pagos: después de `docker compose down` y `up`, su contador de facturas volvió a empezar y emitió otra vez `001-001-000000001`, que ya tenía un pedido guardado en PostgreSQL.

**Hallazgo:** Cocina siempre llegó a la misma réplica de Pedidos. Java guarda en caché la IP que obtiene del DNS al resolver `pedidos`, por lo que no reparte las llamadas RMI entre réplicas.

## Relación con los escenarios de calidad

- **Escenario 1 (mismo pedido con la misma `Idempotency-Key`):** con pedidos en memoria y dos réplicas, se incumple; con PostgreSQL, se cumple.
- **Escenarios 4 y 5 (ver `LISTO` al volver o en vivo):** dependen de que Cocina pueda marcar el pedido en cualquier réplica.

## Evidencia

[Réplicas de Pedidos con pedidos en memoria](evidencias/P03_replicas_pedidos_en_memoria.txt), tomada antes de integrar PostgreSQL:

- El mismo pedido respondió `200` en la réplica que lo creó y `404` en la otra (4 de 6 consultas).
- Un reintento con la misma `Idempotency-Key` cayó en la otra réplica, creó un segundo pedido y Pagos cobró dos veces (`PAG-1` y `PAG-2`).
- Cocina no pudo marcar `LISTO` el pedido de la réplica `172.20.0.6` (3 de 3 intentos), pero sí el de `172.20.0.7`.

[Réplicas de Pedidos con PostgreSQL](evidencias/P03_replicas_pedidos_con_postgres.txt), la misma prueba después de integrar la persistencia:

- Las 6 consultas respondieron `200`, en las dos réplicas.
- Seis reintentos con la misma `Idempotency-Key` devolvieron el mismo pedido, y Pagos registró un solo cobro. La misma clave con otro contenido respondió `409`.
- Cocina marcó el pedido como `LISTO`, y ambas réplicas muestran ese estado.

[Caída de una réplica mientras se crean pedidos](evidencias/P03_caida_contenedor_durante_pedidos.txt): con `pedidos-1` detenido, los 20 pedidos respondieron `201` porque los atendió `pedidos-2`, y PostgreSQL guardó 20 pedidos sin duplicados. Ahí también está el número de factura repetido por Pagos.
