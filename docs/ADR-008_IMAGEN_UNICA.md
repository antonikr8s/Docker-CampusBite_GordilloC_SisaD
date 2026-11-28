# ADR-008: Un solo Dockerfile para los cinco servicios Java

**Estado:** Implementado

**Fecha:** 2026-11-28

## Contexto

CampusBite tiene cinco servicios Java: Pedidos, Pagos, Administración, Cocina y Notificaciones. Los cinco están en el mismo proyecto Maven y se compilan en un solo jar. Lo único que cambia entre ellos es la clase `main` que arranca cada uno:

| Servicio | Clase principal |
|---|---|
| Pedidos | `edu.campusbite.CampusBiteSisaDGordilloCTigreJApplication` |
| Pagos | `edu.campusbite.pagos.PagosMain` |
| Administración | `edu.campusbite.administracion.AdministracionMain` |
| Cocina | `edu.campusbite.cocina.CocinaMain` |
| Notificaciones | `edu.campusbite.notificaciones.NotificacionesMain` |

El enunciado pide que cada servicio corra en su propio contenedor, con un Dockerfile escrito por el equipo, imagen base con versión fija, proceso sin root y capas ordenadas para no reinstalar dependencias en cada cambio.

## Decisión

Usar **un Dockerfile** que construye **una imagen** (`campusbite:latest`). Cada servicio corre en **su propio contenedor** a partir de esa imagen, y elige su clase principal con la variable `MAIN_CLASS` en `docker-compose.yml`.

- **Etapa 1 (build):** `maven:3.10.0-eclipse-temurin-17-alpine`. Copia primero `pom.xml` y descarga las dependencias; después copia `src` y compila.
- **Etapa 2 (ejecución):** `eclipse-temurin:17.0.21.1_2-jre-alpine`. Solo contiene el JRE y `app.jar`, y corre con el usuario `campusbite`.
- **Arranque:** `java -Dloader.main=$MAIN_CLASS -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher`. `java -jar` solo puede arrancar la clase principal del jar (Pedidos); `PropertiesLauncher` es el lanzador de Spring Boot que permite elegir otra.

## Otras opciones

| Opción | Por qué no se usa |
|---|---|
| Un Dockerfile por servicio | Los cinco archivos serían iguales salvo una línea, y el mismo proyecto se compilaría cinco veces. Un cambio en el Dockerfile habría que repetirlo en cinco lugares. |
| Dividir el proyecto en cinco módulos Maven | Cambia la estructura del código de la Práctica 02. El enunciado indica que, fuera de la persistencia, no se programa funcionalidad nueva. |
| `java -jar` con una propiedad distinta por servicio | `java -jar` siempre arranca la misma clase principal definida en el jar. |

## Consecuencias

**A favor:** se compila una sola vez para los cinco servicios. Las reglas del enunciado (versión fija, sin root, capas para caché) se escriben y se revisan en un solo archivo. Cambiar un servicio de clase principal es cambiar una variable en Compose.

**Límite:** la imagen de cada contenedor incluye el código de los cinco servicios, aunque solo ejecute uno. Un cambio en cualquier servicio reconstruye la imagen de todos.

**Riesgo:** el enunciado dice "un Dockerfile escrito por ustedes" para cada servicio. Interpretamos que el requisito es que cada servicio tenga su propio contenedor construido con un Dockerfile del equipo, no un archivo distinto por servicio.

## Relación con los escenarios de calidad

Escenarios 2 y 3 de `ARQUITECTURA.md` (Pagos o Cocina dejan de responder): como todos los contenedores parten de la misma imagen y tienen `restart: unless-stopped`, un servicio que se cae vuelve a arrancar sin pasos manuales.

## Evidencia

- [Caché de capas y usuario sin root](evidencias/P03_cache_capas_dockerfile.txt): al cambiar el código, `mvn dependency:go-offline` quedó `CACHED` y solo se recompiló el proyecto (8,6 s). El proceso corre como `uid=100(campusbite)`.
- [Aislamiento de servicios internos](evidencias/P03_aislamiento_servicios_internos.txt): los seis contenedores Java (cinco servicios, con dos réplicas de Pedidos) arrancan de la misma imagen y quedan `healthy`.
