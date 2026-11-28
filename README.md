# Sistemas Distribuidos

![Logo UPS](assets/00-ups-icc.png)

# CampusBite en Docker

<div align="center">
  <img src="https://cdn.jsdelivr.net/gh/devicons/devicon/icons/docker/docker-original.svg" width="80">
  <img src="https://cdn.jsdelivr.net/gh/devicons/devicon/icons/nginx/nginx-original.svg" width="80">
  <img src="https://cdn.jsdelivr.net/gh/devicons/devicon/icons/postgresql/postgresql-original.svg" width="80">
  <img src="https://cdn.jsdelivr.net/gh/devicons/devicon/icons/spring/spring-original.svg" width="80">
  <img src="https://cdn.jsdelivr.net/gh/devicons/devicon/icons/java/java-original.svg" width="80">
</div>

## Práctica 03: Dockerización de CampusBite

## Autores

**Carlos Antonio Gordillo Tenemaza**
* 📧 Correo: [cgordillot@est.ups.edu.ec](mailto:cgordillot@est.ups.edu.ec)
* 💻 GitHub: [antonikr8s](https://github.com/antonikr8s)

**David Esteban Sisa Buestan**
* 📧 Correo: [dsisab@est.ups.edu.ec](mailto:dsisab@est.ups.edu.ec)
* 💻 GitHub: [Riiiiii1](https://github.com/Riiiiii1)

---

## Descripción

CampusBite es un sistema distribuido para gestionar pedidos de la cafetería del campus. El estudiante crea un pedido desde una página web, consulta su estado y recibe un aviso cuando Cocina lo marca como listo. Sus cinco servicios Java se comunican con REST, Java RMI y WebSocket.

En esta práctica, cada servicio corre en su propio contenedor y todo el sistema se describe en un solo `docker-compose.yml`. La API REST de Pedidos se ejecuta con dos réplicas detrás de un proxy nginx, y los pedidos se guardan en PostgreSQL para que sobrevivan a un reinicio.

El código parte del CampusBite de la Práctica 02 ([repositorio original](https://github.com/Riiiiii1/CampusBite_SisaD_GordilloC_TigreJ), etiqueta `base-practica02` en este repositorio). Los commits posteriores a esa etiqueta corresponden a la Práctica 03.

## Requisitos

- Docker Desktop con Docker Compose.
- Git.

No hace falta instalar Java ni Maven: la imagen se compila dentro de Docker.

## Levantar el sistema

Desde la carpeta del repositorio clonado:

```powershell
copy .env.example .env
docker compose up -d --build
```

En Linux o macOS, el primer comando es `cp .env.example .env`. El archivo `.env` guarda la contraseña de la base de datos y no se sube al repositorio.

La página queda en **http://localhost:8090**. El proxy es el único punto de entrada: Pedidos, Pagos, Administración, Cocina, Notificaciones y PostgreSQL no publican puertos.

## Arquitectura

![Arquitectura de CampusBite en Docker](assets/CampusBite_arquitectura_docker.png)

El detalle de contenedores, redes, volúmenes y puertos está en el [diagrama de despliegue](docs/DESPLIEGUE.md).

## Contenedores

| Contenedor | Función | Mecanismos | Puertos internos |
|---|---|---|---|
| proxy | Único punto de entrada. Reparte `/pedidos`, `/cocina/` y `/ws` | HTTP y WebSocket | 80, publicado en `PROXY_PORT` (8090) |
| pedidos (2 réplicas) | Crea y consulta pedidos; coordina el pago, la venta y el envío a Cocina | REST y RMI | 8080 (REST), 1105 (RMI) |
| pagos | Registra el pago una vez por pedido y genera la factura | RMI | 1101 |
| administracion | Registra ventas y entrega estadísticas | RMI | 1103 |
| cocina | Recibe los pedidos pagados y permite marcarlos como listos | RMI y HTTP | 1102 (RMI), 8084 (HTTP) |
| notificaciones | Avisa al navegador cuando un pedido está listo | RMI y WebSocket | 1104 (RMI), 8081 (WebSocket) |
| postgres | Guarda los pedidos en el volumen `datos-pedidos` | JDBC | 5432 |

## Cómo funciona un pedido

1. El estudiante abre http://localhost:8090 y crea su pedido. El proxy envía `POST /pedidos` a una de las réplicas de Pedidos.
2. Pedidos guarda el pedido en PostgreSQL y solicita el cobro a Pagos por RMI.
3. Con el pago confirmado, Pedidos registra la venta en Administración y envía el pedido a Cocina, ambos por RMI.
4. Cuando el pedido está preparado, el personal de Cocina lo marca como listo desde la página (`/cocina/`). Cocina actualiza el estado en Pedidos por RMI.
5. Cocina avisa a Notificaciones por RMI, y Notificaciones envía el aviso al navegador por WebSocket (`/ws`).
6. Si el estudiante estaba desconectado, al volver la página consulta `GET /pedidos/{id}` y recupera el estado desde PostgreSQL.

## Operaciones frecuentes

| Qué hacer | Comando |
|---|---|
| Ver el estado de los contenedores | `docker compose ps` |
| Ver los logs de un servicio | `docker compose logs -f pedidos` |
| Cambiar el número de réplicas de Pedidos | Editar `PEDIDOS_REPLICAS` en `.env` y ejecutar `docker compose up -d` |
| Cambiar el puerto publicado | Editar `PROXY_PORT` en `.env` y ejecutar `docker compose up -d` |
| Detener el sistema y conservar los pedidos | `docker compose down` |
| Detener el sistema y borrar la base de datos | `docker compose down -v` |

## Documentación

- [Diagrama de despliegue](docs/DESPLIEGUE.md)
- [ADR-005: Persistencia de pedidos en PostgreSQL](docs/ADR-005_PERSISTENCIA_POSTGRES.md)
- [ADR-006: Servicios expuestos y redes](docs/ADR-006_REDES_Y_EXPOSICION.md)
- [ADR-007: Qué servicios se pueden escalar](docs/ADR-007_ESCALABILIDAD.md)
- [ADR-008: Un solo Dockerfile para los cinco servicios Java](docs/ADR-008_IMAGEN_UNICA.md)
- Evidencias: carpeta [docs/evidencias](docs/evidencias) (archivos `P03_*`)
- Bitácoras de IA: [Carlos](docs/BITACORA_IA_DOCKER_CARLOS.md) y [David](docs/BITACORA_IA_DOCKER_DAVID.md)
- Escenarios de calidad de CampusBite, a los que se refieren los ADR: [Arquitectura de CampusBite](docs/ARQUITECTURA.md)
