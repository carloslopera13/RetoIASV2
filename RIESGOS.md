# Riesgos técnicos de volver a producción

Escala: probabilidad e impacto en **Baja**, **Media** o **Alta**. "Estado" dice si ya hay algo hecho o quién debe actuar.

| ID | Riesgo | Probabilidad | Impacto | Mitigación | Responsable o estado |
|---|---|---|---|---|---|
| R-01 | **Secreto de PagosRed en la historia del repositorio.** El `client-secret` de producción está en el commit `15ea8ff` (versión 0.4.0). Ya se sacó del código, pero la historia lo conserva. | Alta (ya está publicado) | Alto: alguien podría hacer transferencias a nombre de la aseguradora | Rotar el secreto en PagosRed antes de salir. El nuevo valor se entrega solo por `PAGOSRED_CLIENT_SECRET`. Acción externa aceptada: rotar el client-secret en PagosRed; no se reescribe la historia (no sirve, el valor ya se copió). | Pendiente: dueño del secreto en PagosRed y operación |
| R-02 | **Devoluciones `EN_PROCESO` sin proceso de conciliación.** Si PagosRed responde 504 o hay timeout, la cancelación queda `EN_PROCESO` hasta que alguien vuelva a llamar al POST de devolución. | Media | Alto: pagos sin confirmar por tiempo indefinido | Un proceso programado que consulte `GET ?referencia` y cierre los estados. Mientras no exista, un reporte diario de cancelaciones `EN_PROCESO` y `FALLIDA`. | Pendiente: no se implementó (el enunciado no lo pide) |
| R-03 | **Pagos duplicados y fallidos del incidente sin conciliar.** 13 cancelaciones con más de una transferencia y 6 `FALLIDA` con transferencia `EN_PROCESO` en PagosRed (logs 39 y 40). La corrección evita casos nuevos, pero no arregla los viejos. | Alta (ya ocurrió) | Alto: dinero pagado de más y estados incorrectos | Conciliación manual con PagosRed y Tesorería antes de reabrir el tráfico: corregir estados y pedir los reversos de lo pagado de más. | Pendiente: Tesorería y operación |
| R-04 | **La medición se hizo en H2, no en PostgreSQL 16.** H2 en memoria no tiene disco ni red y usa otro optimizador. El p95 real puede ser mayor que 530 ms. | Media | Alto: se podría superar el presupuesto de 600 ms | Repetir la prueba contra PostgreSQL 16 con 2 millones de filas y revisar `EXPLAIN ANALYZE`. Crear los índices en producción con `CREATE INDEX CONCURRENTLY`. | Pendiente antes de salir |
| R-05 | **La clave de cifrado no tiene gestor de secretos ni rotación.** Viene de `CANCELACIONES_CLAVE_CIFRADO` y no hay versión de clave. Si se pierde, no se pueden leer el documento ni la cuenta guardados. | Baja | Alto: pérdida de datos del beneficiario, o datos expuestos si la clave se filtra | Guardar la clave en un gestor de secretos con respaldo. Diseñar la rotación con versión de clave y recifrado de los datos. | Pendiente: operación y seguridad |
| R-06 | **`poliza.tomador_documento` sin cifrar.** Solo se cifraron el documento y la cuenta del beneficiario. | Media | Medio: dato personal en claro en la base y en los respaldos | Usar el mismo `CifradoDatosConverter` con una migración de datos y limitar el acceso a la base. | Pendiente |
| R-07 | **Un reenvío usa la cuenta de la solicitud actual.** Mientras PagosRed no tenga la transferencia, un reenvío con otra cuenta cambiaría el destino. El beneficiario sí se valida contra el tomador. | Baja | Medio: pago a una cuenta distinta de la prevista | Decidir con el negocio si se deben usar los datos guardados. Revisar en los logs los reenvíos con cuenta distinta. | Pendiente: decisión de negocio |
| R-08 | **Límite de PagosRed: 15 transacciones por segundo y 10 tokens por minuto.** En días de nómina se puede superar y caer en 429. | Media | Medio: devoluciones que quedan `EN_PROCESO` | El token ya se guarda en caché. Si el volumen lo exige, una cola o un limitador de la tasa de salida. | Parcial: caché hecha, limitador pendiente |
| R-09 | **El simulador no autentica.** No valida el secreto del cliente. Solo se carga con el perfil `local`, pero si alguien activa ese perfil fuera de local, emitiría tokens y registraría transferencias falsas. | Baja | Alto | Nunca activar el perfil `local` fuera de la máquina del desarrollador. Revisar la configuración del despliegue. | Mitigado en código con `@Profile("local")`; vigilar en el despliegue |
| R-10 | **El límite de consultas puede responder 503 en picos.** Con más de 5 consultas esperando más de 1 s por réplica (por ejemplo, el reporte de cierre de flotas), algunas reciben 503. | Media | Bajo: el cliente reintenta y las devoluciones no se afectan | Monitorear los 503. Acordar con `reporte-cierre-flotas` reintentos con espera o un horario. Ajustar `cancelaciones.consulta.*`. | Aceptado; revisar con las métricas |
| R-11 | **Las respuestas de flota son grandes.** El GET no tiene paginación: 15.000 ítems son 2,6 MB por petición. | Media | Medio: memoria y red por petición | Proponer paginación como una versión nueva del contrato (no se cambió porque rompería a los portales). | Pendiente: acuerdo con los portales |
| R-12 | **Spring Boot 3.3.5 sin parches de seguridad.** La versión ya no recibe correcciones. | Media | Alto: vulnerabilidades conocidas en las dependencias | Subir a la última 3.5.x (sigue siendo Spring Boot 3, sin cambio de código esperado) y correr todas las pruebas. | Pendiente |
| R-13 | **Los endpoints no tienen autenticación.** Cualquiera que llegue a la red puede consultar o pedir devoluciones. La autenticación queda fuera del alcance del enunciado. | Media | Alto: acceso no autorizado a datos y pagos | Poner un gateway con autenticación delante del servicio, o mTLS entre servicios, y limitar el acceso por red. | Pendiente: decisión de arquitectura |
| R-14 | **`schema.sql` empieza con `DROP TABLE`.** Si se ejecuta contra PostgreSQL en cada arranque, borra los datos. | Baja | Alto: pérdida de datos | En PostgreSQL usar `spring.sql.init.mode=never` y manejar el esquema con migraciones (por ejemplo Flyway). | Pendiente antes de salir |
| R-15 | **p95 reactivo mayor que 600 ms.** Tras migrar a WebFlux y R2DBC, el GET de cancelaciones midió p95 de 1.289 a 1.587 ms con 200.000 filas y de 2.242 ms con 28 respuestas 503. La versión MVC (commit `364101b`) daba 530 ms con 2 millones de filas. Hipótesis: driver `r2dbc-h2`, mapeo y serialización de 15.000 filas, límite de 5 consultas. | Alta (ya medido) | Alto: se incumple el presupuesto del enunciado (§6) y suben los 503 | Perfilar, medir con el driver R2DBC de PostgreSQL, o volver a la versión MVC (commit `364101b`). | Abierto: el usuario detuvo el ajuste |

## Medición del endpoint más exigido

El endpoint más exigido es `GET /polizas/{numero}/cancelaciones`: es el de mayor volumen de datos y el que causó el incidente. Presupuesto del enunciado: p95 menor que 600 ms con 25 consultas concurrentes, una flota de 4.500 vehículos y 15.000 cancelaciones, y 2 millones de filas en `cancelacion`.

| Métrica | Valor |
|---|---|
| Filas en `cancelacion` | 2.000.001 |
| Peticiones medidas | 200 (25 concurrentes, 8 rondas, tras 3 de calentamiento) |
| p50 | 366 ms |
| **p95** | **530 ms** (cumple los 600 ms) |
| Máximo | 581 ms |
| Respuestas 503 | 0 |
| Tamaño de cada respuesta | 2.625.001 bytes (15.000 ítems, sin filtro de fechas: el peor caso) |

- **Aviso:** la tabla y las notas de abajo son de la versión MVC (530 ms con 2 millones de filas). La versión reactiva actual no cumple: ver R-15.
- **Nota:** la primera medición, antes de la reorganización hexagonal (commit `3fb7bd0`), dio p95 de 424 ms. La tabla es la medición después de ella.
- **Método:** la prueba `ConsultaCancelacionesRendimientoTest` levanta la aplicación completa en un puerto real, carga los datos con SQL masivo en H2 y lanza las peticiones con `java.net.http.HttpClient`. El tiempo incluye la espera por el límite de 5 consultas, la consulta, la serialización y la transferencia. Comando en el `README.md` (`./gradlew rendimiento`).
- **Equipo:** portátil con Intel Core i7-1165G7 (4 núcleos, 8 hilos), 31,7 GB de RAM, Windows 11 y JDK 21. Cliente y servidor en la misma máquina.
- **Límites (ver R-04):** H2 en memoria y no PostgreSQL 16; una sola réplica; sin la carga de los otros dos servicios ni de las devoluciones; datos sintéticos uniformes. Es un orden de magnitud, no una garantía para producción.
