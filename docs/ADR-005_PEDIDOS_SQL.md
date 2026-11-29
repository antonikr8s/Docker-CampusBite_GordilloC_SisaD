# ADR-005: Persistencia de pedidos en PostgreSQL

**Estado:** Implementado con las pruebas automatizadas.

**Fecha:** 2026-11-29

## Contexto

En la práctica anterior, ServicioPedidos guardaba los datos en memoria: cuando se apagaban los servidores, no podía recordar los pedidos guardados ni tener un historial visible. Todo se encontraba en arrays y mapas.

Al ejecutar las dos réplicas detrás de un proxy aparecieron tres problemas:

- Una réplica podía devolver 404 al consultar un pedido creado por la otra.
- La misma clave de idempotencia podía generar dos pedidos distintos y dos cobros.
- Cocina podía llamar por RMI a una réplica que desconocía el pedido y no podía actualizarlo a LISTO.

Necesitábamos conservar los pedidos después de un reinicio de despliegue y compartir estados entre las dos réplicas.

## Decisión

### 1. PostgreSQL será el almacenamiento compartido de Pedidos

Sustituimos los mapas de ServicioPedidos por un repositorio JDBC. Ambas réplicas leen y actualizan la misma tabla `pedidos`.

Elegimos PostgreSQL porque permite almacenamiento persistente, restricciones de unicidad y actualizaciones atómicas para coordinar las réplicas.

### 2. Los datos se conservan en un volumen de Docker

PostgreSQL se ejecuta en su propio contenedor y utiliza el volumen `datos-pedidos`.

`docker compose down` elimina los contenedores y conserva el volumen. Al ejecutar nuevamente `up`, PostgreSQL recupera los datos almacenados.

### 3. La idempotencia se controla mediante una restricción de base de datos

La columna `idempotency_key` es obligatoria y única.

Al crear un pedido, el repositorio intenta insertar la fila. Si la clave ya existe, recupera el pedido guardado y compara los datos de la solicitud:

- Misma clave y mismos datos devuelven el mismo pedido.
- Misma clave con datos diferentes devuelve 409.

### 4. El procesamiento utiliza una reserva temporal por pedido

Los bloqueos Java solo coordinaban hilos de una misma JVM. Para coordinar las réplicas añadimos `token_procesamiento` y `procesamiento_hasta`.

Una réplica adquiere la reserva mediante un `UPDATE` condicional. La reserva tiene una duración de 60 segundos y se renueva antes de las llamadas remotas. Las actualizaciones del procesamiento comprueban el token y su vigencia.

### 5. Cada confirmación se guarda antes de continuar

Después de recibir el comprobante de Pagos, Pedidos lo persiste antes de intentar registrar la venta. También guarda la confirmación de Administración y el resultado del envío a Cocina.

Un reintento recupera esos datos y continúa con los pasos pendientes. Si una respuesta se pierde después de que el servicio remoto realizó la operación, la recuperación depende también de la idempotencia de ese servicio por `pedidoId`.

### 6. Cocina puede actualizar el pedido desde cualquier réplica

`marcarListo()` realiza la actualización en PostgreSQL. La consulta comprueba que exista pago confirmado, que se haya intentado el envío a Cocina y que la preparación permita el cambio.

Una confirmación tardía de recepción conserva un estado LISTO ya registrado, evitando que retroceda a RECIBIDO.

### 7. La conexión utiliza JDBC y variables de entorno

La dirección, el nombre de la base, el usuario y la contraseña se reciben mediante las variables `DB_*` acordadas con Carlos.

## Alternativas descartadas

| Opción | Motivo para descartarla |
|---|---|
| Mantener los mapas en memoria | Cada réplica tendría datos diferentes y los perdería al reiniciarse. |
| Usar sesiones fijas en el proxy | Dependería de una réplica concreta y no resolvería por sí sola las llamadas RMI de Cocina ni la persistencia. |
| Guardar los pedidos en archivos locales | Habría que resolver la escritura concurrente y el acceso compartido entre contenedores. |

## Consecuencias

**A favor:**

- Las réplicas comparten pedidos y claves de idempotencia.
- El estado de Pedidos puede sobrevivir a la recreación de los contenedores.
- Los pasos confirmados se recuperan desde la base de datos.

**Límites:**

- PostgreSQL pasa a ser una dependencia necesaria para Pedidos.
- Una reserva vencida requiere un nuevo intento para retomar el procesamiento.
- Una llamada remota puede seguir ejecutándose después del vencimiento de la reserva. El token protege las escrituras en Pedidos y los servicios internos deben conservar su deduplicación.

## Relación con los escenarios de calidad

- **Escenario 1 — solicitudes duplicadas.** La clave única permite reconocer el mismo pedido entre réplicas.
- **Escenario 2 — Pagos lento o apagado.** Se conserva el pedido y el comprobante confirmado para permitir recuperación.
- **Escenario 3 — Cocina no disponible.** Se guarda `PENDIENTE_ENVIO` y puede reintentarse usando el mismo ID.

## Evidencia

Hasta ahora verificamos:

- Que los tests pasaron utilizando H2, donde se cambió la construcción de los constructores adaptados a ServicioPedidos.
- Que el despliegue arrancó con las dos réplicas de Pedidos.
- Que PostgreSQL almacenó los dos pedidos de prueba y, al bajar los contenedores de Docker, volvieron a aparecer. Es decir, hubo persistencia después de apagar el servidor. Esto se comprobó con una consulta SQL.

Registros de las pruebas en el sistema completo:

- [Persistencia tras reinicio](evidencias/P03_persistencia_tras_reinicio.txt): después de `docker compose down` y `up`, el pedido sigue disponible en las dos réplicas.
- [Réplicas con PostgreSQL](evidencias/P03_replicas_pedidos_con_postgres.txt): las dos réplicas responden `200`, la misma `Idempotency-Key` devuelve el mismo pedido con un solo cobro y Cocina marca `LISTO` sin importar la réplica.
- [Caída de una réplica](evidencias/P03_caida_contenedor_durante_pedidos.txt): con una réplica detenida se crearon 20 pedidos sin errores ni duplicados.