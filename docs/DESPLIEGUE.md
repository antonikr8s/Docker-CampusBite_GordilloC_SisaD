# Diagrama de despliegue de CampusBite

```mermaid
flowchart LR
    nav["Navegador del estudiante"]

    subgraph pc["PC anfitriona"]
        puerto(["Puerto publicado<br/>${PROXY_PORT} = 8090"])
    end

    subgraph frontend["Red frontend"]
        proxy["proxy<br/>nginx:1.30.8-alpine<br/>:80"]
    end

    subgraph backend["Red backend (internal: true)"]
        ped1["pedidos-1<br/>REST :8080 · RMI :1105"]
        ped2["pedidos-2<br/>REST :8080 · RMI :1105"]
        pagos["pagos<br/>RMI :1101"]
        admin["administracion<br/>RMI :1103"]
        cocina["cocina<br/>HTTP :8084 · RMI :1102"]
        notif["notificaciones<br/>WebSocket :8081 · RMI :1104"]
        pg[("postgres<br/>postgres:17.12-alpine<br/>:5432")]
    end

    vol[["Volumen<br/>datos-pedidos"]]

    nav -->|HTTP / WebSocket| puerto --> proxy
    proxy -->|"/ y /pedidos (REST)"| ped1
    proxy -->|"/ y /pedidos (REST)"| ped2
    proxy -->|"/cocina/ (HTTP)"| cocina
    proxy -->|"/ws (WebSocket)"| notif
    ped1 & ped2 -->|RMI| pagos
    ped1 & ped2 -->|RMI| admin
    ped1 & ped2 -->|RMI| cocina
    cocina -->|"RMI: marcarListo"| ped2
    cocina -->|"RMI: notificarListo"| notif
    ped1 & ped2 -->|JDBC| pg
    pg --- vol
```

## Contenedores

| Contenedor | Imagen | Red | Puerto publicado en la PC | Puertos internos |
|---|---|---|---|---|
| proxy | `nginx:1.30.8-alpine` | frontend y backend | `${PROXY_PORT}` (8090) → 80 | 80 |
| pedidos (2 réplicas) | `campusbite:latest` | backend | ninguno | 8080 (REST), 1105 (RMI) |
| pagos | `campusbite:latest` | backend | ninguno | 1101 (RMI), 8082 |
| administracion | `campusbite:latest` | backend | ninguno | 1103 (RMI), 8083 |
| cocina | `campusbite:latest` | backend | ninguno | 1102 (RMI), 8084 (HTTP) |
| notificaciones | `campusbite:latest` | backend | ninguno | 1104 (RMI), 8081 (WebSocket) |
| postgres | `postgres:17.12-alpine` | backend | ninguno | 5432 |

Los cinco servicios Java usan la misma imagen `campusbite:latest`. Cada uno arranca una clase principal distinta mediante la variable `MAIN_CLASS`.

## Redes

- **frontend:** red normal. Solo la usa el proxy, que publica el único puerto hacia la PC.
- **backend:** red `internal: true`. No tiene salida a Internet ni recibe conexiones desde fuera. Aquí están los servicios Java y PostgreSQL. Se comunican por el nombre del servicio (`pagos`, `cocina`, `postgres`…) usando el DNS interno de Docker.

## Volúmenes

- **datos-pedidos:** guarda `/var/lib/postgresql/data`. Se conserva con `docker compose down` y solo se borra con `docker compose down -v`.
- **./db/init** (carpeta del repositorio, solo lectura): Postgres ejecuta sus scripts SQL la primera vez, cuando el volumen está vacío.

## Orden de arranque

Cada servicio tiene un `healthcheck` y sus dependencias usan `condition: service_healthy`:

1. `postgres`, `pagos`, `administracion` y `notificaciones`
2. `cocina` (espera a `notificaciones`)
3. `pedidos` (espera a `postgres`, `pagos`, `administracion` y `cocina`)
4. `proxy` (espera a `pedidos`, `cocina` y `notificaciones`)

Cocina no espera a Pedidos: Pedidos necesita a Cocina para arrancar, y Cocina solo llama a Pedidos cuando un pedido pasa a `LISTO`.
