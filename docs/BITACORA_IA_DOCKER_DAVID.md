# Bitácora de IA – David Sisa (Práctica 03: Docker)

**Herramienta:** Codex, usado como asistente para completar código rutinario y generalizar cambios que requerían implementar variables.

| # | Qué le pedí | Qué me respondió | Qué hice yo / el grupo |
|---|---|---|---|
| 1 | Acabo de cambiar la firma del constructor de los siguientes métodos en `ServicioPedidos` y en el repositorio de Pedidos. En el test de Cocina ya cambié la firma del constructor usando `Repository`. Haz lo mismo con los tests restantes; te paso los métodos y cambias los que construyen `RepositorioPedidos`. | Añadió una variable `final` de tipo `RepositorioPedidos` en cada test y pasó el argumento en la construcción de cada variable que depende de esa información. | Me quedé con estos cambios. Es un trabajo repetitivo y fácil de agilizar. |
| 2 | Generar un método de mapeo de SQL a la vista `VistaPedido`. Revisar el método `buscarPorClave`, recorrer los resultados con un método privado y añadir `null` para el comprobante. | Entregó el código completo del método privado que mapea los resultados de las consultas a `VistaPedido`. | El código inicial me sirvió para ese método en concreto, pero tuve que modificarlo para otros métodos que creé sobre la marcha. |
| 3 | Dame el comando de Maven para compilar un proyecto con Spring Boot y RMI. | Entregó el comando. | Al inicio no funcionó, porque el comando estaba escrito para PowerShell y yo lo ejecutaba en CMD. Me dio error y tuve que agregar `.\` al inicio. |

## Reflexión

- **Dónde la IA no aplicaba:** proporciona comandos sin tomar en cuenta el contexto del usuario, por ejemplo si ejecuta en CMD o en PowerShell.
- **Lo que no anticipó:** no preguntó qué terminal usaba ni ofreció una alternativa para otro entorno.
- **Qué aprendí:** la IA no siempre considera el entorno ni el orden de los cambios. Me dio un comando para PowerShell cuando estaba usando CMD, por lo que tuve que corregir su ejecución.