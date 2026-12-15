# Incidente del 30 de noviembre de 2026

Cómo leer este documento:

- "Log n" es la línea n del extracto de logs del incidente (sección 4.1 del enunciado).
- Las líneas de código de la sección de causa raíz son las del **código base recibido** (commit `15ea8ff`), antes de corregir. Las rutas de la sección de corrección son las actuales y reflejan la reorganización hexagonal del commit `3fb7bd0`.

## Resumen

El 30 de noviembre, después de una migración de datos históricos, el servicio dejó de responder y se reinició dos veces por falta de memoria. Una consulta de solo lectura (`GET /polizas/{numero}/cancelaciones`) dejó sin servicio a las devoluciones.

La causa raíz: `ConsultaCancelacionesService.porPoliza` leía **toda la tabla `cancelacion`** para filtrar una sola póliza. Con 100 veces más filas tras la migración, cada consulta tardaba segundos, llenaba la memoria y retenía una conexión del pool.

La acción de operación de las 08:52 (más memoria, pool de 40, tres réplicas) empeoró todo: pidió más conexiones de las que permite la base de datos y extendió el problema a otro servicio.

La corrección de la causa raíz está en el commit **`ed93617`**.

## Línea de tiempo

| Hora | Log | Qué pasó |
|---|---|---|
| 07:58 | 01-03 | Estado normal: pool de 10 con 1 conexión activa, memoria al 28 %, p95 del GET en 120 ms y de la devolución en 1,2 s. |
| 08:00 | 04 | Arranca `job-migracion-historico` (datos de 2015 a 2026 del sistema anterior). |
| 08:41:12 | 05 | Termina la migración: 1.894.192 filas nuevas. La tabla `cancelacion` queda con 1.912.406 filas. |
| 08:41:30 | 06-07 | Un GET de una póliza con **un solo ítem** tarda 6,2 s: 509.193 consultas SQL, 1.912.406 filas leídas y 2.421.598 entidades cargadas. |
| 08:41:31 | 08 | Primera pausa del recolector de basura (1,1 s), memoria al 79 %. |
| 08:41:44 | 09 | GET de la flota FL-420388: 11.873 ítems, 2,9 MB, 7,4 s. |
| 08:41:52 | 10 | Pool con 7 de 10 conexiones activas y 2,4 s de espera por una conexión; memoria al 88 %. p95 del GET en 7,1 s y de la devolución en 6,8 s: las consultas ya frenan las devoluciones. |
| 08:42:03 a 08:42:34 | 11-21 | La devolución C-26-0431 espera 2,9 s por una conexión (12), el portal corta a los 5 s y reenvía (15-16), PagosRed tarda 8,1 s (17), hay reintentos (19-20) y termina en 31,2 s (21) con dos transferencias (17 y 20). |
| 08:43:10 a 08:43:12 | 22-23 | `reporte-cierre-flotas` pide dos flotas (9.402 y 11.873 ítems): 9,8 s y 10,4 s. |
| 08:43:19 | 24 | Pausa del recolector de 2,6 s, memoria al 96 %. |
| 08:43:24 | 25 | La devolución C-26-0437 falla con 500: no hay conexión libre tras 30 s. |
| 08:43:27 a 08:43:28 | 26-27 | `OutOfMemoryError` dentro de `ConsultaCancelacionesService.porPoliza`. El pod se reinicia (límite de 2 GiB). |
| 08:43:58 a 08:44:30 | 28-29 | El pod vuelve. Las métricas son normales mientras no llegan consultas de flota. |
| 08:45:02 | 30 | Otra consulta de FL-420388: 8,9 s. |
| 08:46:40 | 31 | Segundo reinicio por falta de memoria. |
| **08:52** | 32 | **Operación sube la memoria de 2 a 4 GiB, el pool de 10 a 40 y las réplicas de 2 a 3.** |
| 08:58:45 | 33 | Pool de 40 con 38 conexiones activas, CPU de la base al 98 %. p95 del GET en 16,2 s y de la devolución en 12,7 s: peor que antes. |
| 08:59:10 a 08:59:11 | 34-35 | PostgreSQL rechaza conexiones (`max_connections=100`). `job-recaudo`, de otro servicio, no obtiene conexión. |
| 09:02:40 | 36-37 | PagosRed responde 429 al pedir el token (14 pedidos en un minuto). La devolución C-26-0452 falla en el intento 3. |
| 09:30 | 38 | Se retira el servicio. Las devoluciones pasan a trámite manual. |
| 10:15 | 39-40 | Conciliación: 13 cancelaciones con más de una transferencia (C-26-0431 con 3) y 6 en `FALLIDA` cuya transferencia estaba `EN_PROCESO` en PagosRed. |

## Causa raíz

**El método `porPoliza` cargaba toda la tabla en memoria para devolver unas pocas filas.**

Código base, `src/main/java/co/cordillera/cancelaciones/servicio/ConsultaCancelacionesService.java`:

- **Línea 24:** `cancelacionRepository.findAll()` lee las 1,9 millones de filas en cada consulta. Log 07: `filas_leidas_cancelacion=1912406`.
- **Línea 25:** `c.getVehiculo().getPoliza().getNumero()` recorre dos relaciones `LAZY` (`dominio/Cancelacion.java:23` y `dominio/Vehiculo.java:21`). Hibernate hace una consulta por cada vehículo y póliza distintos (problema N+1). Log 07: `consultas=509193` y `entidades_cargadas=2421598`.
- **Líneas 26 a 28:** el filtro por fechas y el orden se hacen en Java, sobre la lista completa.
- **Línea 22:** `@Transactional(readOnly = true)` mantiene una conexión del pool durante todo ese trabajo, que dura segundos.
- `schema.sql` (líneas 15 a 41) no tenía índices en `vehiculo.poliza_numero` ni en `cancelacion.placa`: aunque se hubiera filtrado en la base, habría recorrido toda la tabla.

Cómo los logs confirman la cadena:

1. La migración multiplica la tabla por cerca de 100 (log 05).
2. Cada GET, aunque devuelva un ítem, lee la tabla entera con N+1 (logs 06 y 07) y tarda de 6 a 10 s (logs 06, 09, 22, 23 y 30). La causa no es el tamaño de la respuesta: el GET de un ítem tarda lo mismo.
3. Millones de entidades en memoria provocan pausas del recolector (logs 08 y 24) y el `OutOfMemoryError` ocurre justo en `porPoliza` (log 26). Siguen los reinicios (logs 27 y 31).
4. Cada consulta retiene una conexión durante segundos. Con varias a la vez, el pool de 10 se agota (log 10: 7 activas y 2,4 s de espera) y las devoluciones no consiguen conexión (logs 12, 16 y 25). Por eso una consulta dejó sin servicio a las devoluciones, algo que el enunciado prohíbe.

## Factor agravante: los duplicados de pago

Los 13 pagos duplicados (log 39) no los causó la consulta, pero la lentitud los provocó. Código base:

- `DevolucionService.pagar` tenía `@Transactional` en la línea 28 y llamaba a `pagosRedClient.transferir` en la línea 49. La conexión quedaba tomada durante toda la llamada HTTP a PagosRed (hasta 8 s, logs 12, 16, 17, 20 y 21).
- Cada reintento usaba una referencia nueva, así que PagosRed no podía detectar el duplicado (logs 17 y 20). El portal además corta a los 5 s y reenvía (logs 15 y 16).
- Un 504 o un error se marcaba como `FALLIDA` aunque la transferencia existiera (log 40).
- Se pedía un token nuevo en cada intento y PagosRed respondió 429 (logs 36 y 37).
- `spring.jpa.open-in-view` no estaba definido, así que Spring Boot lo deja activo: cada petición retenía la conexión hasta escribir la respuesta.

Estos defectos se corrigieron en la Parte 2: el commit `8085280` (referencia fija, timeouts cortos sin reintentos, token en caché), el `8d11144` (llamada a PagosRed fuera de la transacción, con reserva atómica del pago) y el `1571f01` (`open-in-view: false`). Detalle en `REVISION.md`.

## Efecto de la acción de las 08:52

Operación subió la memoria a 4 GiB, el pool a 40 y las réplicas a 3 (log 32). No tocó la causa. El resultado fue peor:

- **Se superó el límite de la base de datos.** 40 conexiones × 3 réplicas = **120** conexiones posibles, y `max_connections` es **100** y se comparte con otros dos servicios. PostgreSQL respondió que había demasiados clientes (log 34) y `job-recaudo`, de otro servicio, se quedó sin conexión (log 35). El incidente se extendió.
- **Más conexiones permitieron más consultas completas a la vez.** Cada una sigue leyendo toda la tabla. La CPU de la base llegó al 98 % y los tiempos empeoraron: p95 del GET en 16,2 s (antes 7,1 s) y de la devolución en 12,7 s (antes 6,8 s), logs 33 y 10.
- **Más memoria solo aplaza el `OutOfMemoryError`.** El consumo crece con el tamaño de la tabla y con cada consulta simultánea, no con la memoria disponible. Si la tabla sigue creciendo o llegan más consultas, vuelve a fallar.
- La acción adecuada era limitar o desactivar la consulta mientras se corregía, no ampliar recursos.

## Corrección

**Causa raíz: commit `ed93617`** (`fix(consulta): filtrar las cancelaciones por póliza y rango en la base con proyección e índices`).

- `infrastructure/adapter/out/persistence/CancelacionJpaRepository.java` (método `resumenPorPoliza`, líneas 34 a 43): una sola consulta que une cancelación con vehículo, filtra por `v.poliza.numero`, aplica el rango opcional `desde` y `hasta` sobre `fecha_solicitud`, ordena por `fecha_solicitud` y `id` y entrega directamente el `CancelacionResumenVista`. No carga entidades y no hay N+1.
- `application/service/ConsultaCancelacionesService.java`: solo llama al puerto de salida `CancelacionRepositoryPort` (línea 25). Ya no abre una transacción larga.
- `schema.sql` (líneas 45 y 46): índices `idx_vehiculo_poliza` e `idx_cancelacion_placa_fecha_solicitud`.
- El contrato de la respuesta no cambia (mismos campos y orden por fecha).

**Corrección complementaria: commit `2fc7a5d`** (límite de consultas concurrentes).

- `application/service/LimiteConsultasConcurrentes.java`: un semáforo permite como máximo 5 consultas a la vez por réplica y espera hasta 1 s (`cancelaciones.consulta.max-concurrentes` y `cancelaciones.consulta.espera-maxima` en `application.yml`). Se usa en `application/service/ConsultaCancelacionesService.java`, línea 25, antes de tocar la base (antes de la reorganización estaba en `PolizaController`, línea 35).
- Si no hay permiso, el servicio responde **503** con el mensaje genérico y la cabecera `Retry-After: 1` (`infrastructure/adapter/in/web/ManejadorErrores.java`, líneas 34 a 40; la excepción `ConsultaSaturadaException` está en `application/port/in`).
- Con el pool en 10 conexiones, las consultas usan como máximo 5 y siempre quedan al menos 5 para las devoluciones. Con 2 réplicas, el servicio usa 20 de las 100 conexiones de la base.

**Correcciones complementarias del incidente (Parte 2):** commit `8d11144` (la llamada a PagosRed sale de la transacción y no hay reintentos) y commit `1571f01` (`open-in-view: false`).

## Evidencia

Prueba de rendimiento `ConsultaCancelacionesRendimientoTest` (commit `eff58f1`; cifras repetidas después de la reorganización hexagonal, commit `3fb7bd0`; antes de ella el p95 fue 424 ms), con la aplicación completa, 2.000.001 filas en `cancelacion`, una flota de 4.500 vehículos y 15.000 cancelaciones, y 25 consultas concurrentes sin filtro de fechas (el peor caso, 2,6 MB por respuesta):

| Métrica | Valor |
|---|---|
| Peticiones medidas | 200 |
| p50 | 366 ms |
| **p95** | **530 ms** (el enunciado pide menos de 600 ms) |
| Máximo | 581 ms |
| Respuestas 503 | 0 |

Antes de la corrección, con 1,9 millones de filas, una consulta tardaba entre 6,2 y 10,4 s (logs 07, 09, 22 y 23) y terminaba en `OutOfMemoryError`. La medición se hizo con H2 en memoria, no con PostgreSQL 16; los límites de esa medición están en `RIESGOS.md` y en `DECISIONES.md`. Cómo repetirla: ver el `README.md`.
