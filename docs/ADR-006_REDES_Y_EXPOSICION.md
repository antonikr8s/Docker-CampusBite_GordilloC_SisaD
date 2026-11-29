# ADR-006: Servicios expuestos y organización de las redes

**Estado:** Implementado

**Fecha:** 2026-11-28

## Contexto

En la Práctica 02, cada servicio de CampusBite abría sus propios puertos en la PC: Pedidos en 8080, Notificaciones en 8081, Cocina en 8084 y un puerto RMI por servicio entre 1101 y 1105. La página llamaba directamente a `localhost:8080`, `localhost:8084` y `ws://localhost:8081`.

En Docker, el enunciado pide que exista un solo punto de entrada y que la base de datos y los servicios internos no sean accesibles desde fuera. Además, Pedidos se ejecuta con dos réplicas, por lo que el navegador no puede apuntar a un contenedor concreto.

## Decisión

- **Un proxy nginx es el único servicio con `ports:`.** Publica `${PROXY_PORT}` (8090 por defecto) y reparte las rutas: `/` y `/pedidos` a Pedidos, `/cocina/` a Cocina y `/ws` a Notificaciones.
- **Dos redes:**
  - `frontend`: solo el proxy. Es la red que recibe el puerto publicado.
  - `backend` con `internal: true`: los cinco servicios Java, PostgreSQL y el proxy. No acepta conexiones desde fuera ni tiene salida a Internet.
- **Los servicios se encuentran por nombre** (`pagos`, `cocina`, `postgres`…). Las direcciones y puertos se leen de variables de entorno (`PAGOS_HOST`, `PEDIDOS_HOST`, `DB_HOST`…); sin variables, el código usa `localhost`, como en la Práctica 02.
- **RMI no se publica.** Como todos los servicios están en la misma red, el puerto dinámico (`exportObject(..., 0)`) no es un problema. Cada contenedor anuncia su propia IP en los stubs con `-Djava.rmi.server.hostname=$(hostname -i)`, para que la respuesta llegue a la réplica que exportó el objeto.
- **La página usa rutas relativas** (`/pedidos`, `/cocina/pedidos`, `ws://<host>/ws`), así que funciona con cualquier valor de `PROXY_PORT`.
- **Las credenciales van en `.env`, que no se sube al repositorio.** En Windows, `iniciar.cmd` (y en Linux o macOS, `iniciar.sh`) crea `.env` desde `.env.example` si falta y ejecuta `docker compose up -d --build`. Si falta `.env`, Compose se detiene con el mensaje "Copie .env.example a .env antes de levantar el sistema" en lugar de arrancar con una contraseña vacía.

## Otras opciones

| Opción | Por qué no se usa |
|---|---|
| Publicar el puerto de cada servicio, como en la Práctica 02 | Deja Pagos, Administración y la base de datos accesibles desde la PC, y el navegador tendría que elegir una réplica de Pedidos. |
| Una sola red para todo | El proxy y los servicios internos quedarían en la misma red que recibe tráfico externo. Con dos redes, solo el proxy está en contacto con el exterior. |
| Escribir una contraseña por defecto en `docker-compose.yml` para arrancar con un solo comando | El enunciado pide no subir credenciales al repositorio. El script prepara `.env` localmente; la contraseña de ejemplo es solo para desarrollo y debe cambiarse para otros entornos. |
| Fijar `java.rmi.server.hostname` con el nombre del servicio | Con dos réplicas, `pedidos` puede resolver a la otra réplica, que no tiene el objeto exportado, y la llamada RMI falla. |

## Consecuencias

**A favor:** desde la PC solo responde el puerto del proxy. Los tres mecanismos (REST, RMI y WebSocket) siguen funcionando, y el número de réplicas o el puerto publicado se cambian desde `.env`.

**Límite:** el proxy agrega la cabecera `X-Replica` con la IP interna de la réplica que respondió. La dejamos para comprobar el reparto entre réplicas; en un despliegue real se quitaría.

**Hallazgo:** al principio, el navegador recibía `403` al crear un pedido. nginx enviaba la cabecera `Host` sin el puerto y Spring trataba la petición como de otro origen (`@CrossOrigin` de `ApiPedidos`). Se corrigió con `proxy_set_header Host $http_host`.

## Relación con los escenarios de calidad

Escenarios 4 y 5 de `ARQUITECTURA.md`: la página sigue consultando el estado y recibiendo el aviso `LISTO`, ahora a través de un único punto de entrada.

## Evidencia

- [Aislamiento de servicios internos](evidencias/P03_aislamiento_servicios_internos.txt): desde la PC, los puertos 8080–8084, 1101–1105 y 5432 no responden; el proxy responde `200`. Dentro de `backend`, Cocina sí alcanza a los demás servicios y la red no tiene salida a Internet.
