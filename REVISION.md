# Revisión del servicio cancelaciones-autos

Cómo leer este documento:

- Las líneas (`archivo:línea`) son las del **código base recibido** (commit `15ea8ff`). Después de corregir, las líneas cambiaron. Las rutas de las filas "Corrección" son las actuales y reflejan la reorganización hexagonal del commit `3fb7bd0`.
- Severidad: **bloqueante** (el servicio no puede volver a producción), **alta**, **media**, **baja**.
- "Log n" es la línea n del extracto de logs del 30 de noviembre (sección 4.1 del enunciado).
- Regla del enunciado: se corrigen los bloqueantes y los altos. Los medios y bajos se registran; aquí también se corrigieron los que eran pequeños.

## Parte 1: reglas de negocio y datos

### Contraste con el cálculo manual (C-26-0001)

La cancelación C-26-0001 (GQT418, solicitud 2026-06-10, prima 3.285.000, vigencia 2026-03-01 a 2027-02-28) fue calculada a mano por el área técnica en **2.138.400**.

- Con las reglas del glosario: la vigencia tiene 365 días (ambos días cuentan), los días corridos son 101 y quedan 264 días sin devengar. Prima no devengada = 3.285.000 × 264 ÷ 365 = 2.376.000. Menos la retención del 10 %: **2.138.400**. Es igual al cálculo manual.
- El código base daba **2.136.152**: contaba 364 días de vigencia (no sumaba el día final) y además redondeaba con `double` y `Math.round`. Esa es la explicación de "devoluciones que no cuadran con sus cálculos".
- Después de la corrección, la prueba `CalculadoraDevolucionTest` espera 2.138.400. Antes la prueba esperaba 2.136.152, es decir, validaba el error.

### Hallazgos

#### P1-01 Días de vigencia sin contar el último día
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CalculadoraDevolucion.java:21` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | `DAYS.between(desde, hasta)` da 364. El glosario dice que en la vigencia "ambos días cuentan", así que son 365. Todas las devoluciones salían distintas al cálculo manual (C-26-0001: 2.136.152 en vez de 2.138.400). |
| Corrección | Se suma 1 a los días de vigencia. Commit `1b182a4`. |

#### P1-02 Redondeo con decimales
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CalculadoraDevolucion.java:17, 25-27` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | Usa `double` y `Math.round`, que redondean. El glosario dice "las fracciones se descartan". |
| Corrección | Aritmética entera con `long`: `prima × (dv − dc) × (9 o 10) ÷ (dv × 10)`, con un solo truncamiento al final. Commit `1b182a4`. |

#### P1-03 Retención del 10 % también en la revocación
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CalculadoraDevolucion.java:26` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | La retención solo aplica a la solicitud del tomador. En la revocación de la aseguradora se devuelve la prima no devengada completa. C-26-0004 y C-26-0008 salían con 10 % menos. |
| Corrección | La retención solo se aplica a `SOLICITUD_TOMADOR`. Resultado: C-26-0004 = 1.755.000 y C-26-0008 = 1.900.000. Commit `1b182a4`. |

#### P1-04 Se ignora la pérdida total indemnizada
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CalculadoraDevolucion.java:19-28` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | Si en la vigencia se indemnizó una pérdida total por daños (PTD) o un hurto, la prima se considera devengada y la devolución es 0 (C-26-0002 y C-26-0005). El código devolvía dinero. |
| Corrección | Devuelve 0 si hay siniestro PTD o HURTO con fecha dentro de la vigencia. Un PPD no cambia el valor (C-26-0003 tiene PPD). Commit `1b182a4`. |

#### P1-05 Una devolución de 0 no cierra la cancelación
| Campo | Detalle |
|---|---|
| Archivo y línea | `dominio/EstadoCancelacion.java:3-7`; `dominio/Cancelacion.java:79` |
| Severidad | Alta |
| Por qué es un defecto aquí | "Una devolución de 0 cierra la cancelación sin transferencia." La cancelación quedaba en CALCULADA y se podía mandar a pagar. |
| Corrección | Nuevo valor del enum `CERRADA` (no es una entidad nueva). El constructor lo asigna cuando el valor es 0 y `DevolucionService.pagar` responde 422 sobre una cancelación cerrada, sin llamar a PagosRed. Commit `aa0ccae`. |

#### P1-06 Fecha efectiva anterior a la solicitud
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CancelacionService.java:36` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | Para el tomador la fecha efectiva es la de solicitud o una posterior, "nunca anterior". C-26-0003 (solicitud 2026-11-25, fecha indicada 2026-11-01) debe dar 422. |
| Corrección | Si la fecha indicada es anterior a la solicitud se lanza `ReglaNegocioException` (422). Commit `aa0ccae`. |

#### P1-07 La revocación no suma 10 días
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CancelacionService.java:36` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | En la revocación de la aseguradora la fecha efectiva es la solicitud más 10 días calendario (aviso escrito que exige la ley). El código usaba la fecha indicada o la de solicitud. |
| Corrección | Revocación = solicitud + 10 días; se ignora la fecha que envíe el cliente. Commit `aa0ccae`. |

#### P1-08 Fecha efectiva fuera de la vigencia
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CancelacionService.java:38` |
| Severidad | Alta |
| Por qué es un defecto aquí | Solo validaba el final de la vigencia. Una fecha anterior al inicio da días corridos negativos y una devolución mayor que la prima. |
| Corrección | Valida que la fecha esté entre `vigencia_desde` y `vigencia_hasta`; si no, 422. Commit `aa0ccae`. |

#### P1-09 Un vehículo se podía cancelar dos veces en la misma vigencia
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CancelacionService.java:31-47`; `schema.sql:25-41` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | "Un vehículo se cancela una sola vez por vigencia" (C-26-0007 debe dar 422). El código no lo revisaba y la base de datos tampoco lo impedía, así que dos solicitudes simultáneas creaban dos cancelaciones. |
| Corrección | Consulta previa `existsByVehiculoPlacaAndFechaEfectivaBetween`, columna `vigencia_desde` y restricción `UNIQUE (placa, vigencia_desde)` en la base. Se usa `saveAndFlush` y una violación de la restricción se responde 422. Commit `aa0ccae`. |

#### P1-10 Placa inexistente daba 404
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/CancelacionService.java:33` |
| Severidad | Media |
| Por qué es un defecto aquí | El contrato de `POST /cancelaciones` solo define 201, 422 y 400. Una placa que no existe es una cancelación que "no procede". |
| Corrección | Responde 422 (decisión D-06). Commit `aa0ccae`. |

#### P1-11 Entradas inválidas caían en 500
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/ManejadorErrores.java:26-29` |
| Severidad | Alta |
| Por qué es un defecto aquí | Un motivo desconocido, un JSON mal formado, una fecha mal escrita o un `desde`/`hasta` inválido daban 500. El contrato dice 400. |
| Corrección | `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException` y `MethodArgumentNotValidException` responden 400. Commit `8bbbf8c`. |

#### P1-12 El 500 mostraba mensajes internos
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/ManejadorErrores.java:31-34` |
| Severidad | Alta (seguridad) |
| Por qué es un defecto aquí | Devolvía `clase: mensaje` de la excepción: nombres de clases y trozos de SQL llegaban a los portales. |
| Corrección | Mensaje fijo `Error interno`; la traza completa solo se escribe en el log. Commit `8bbbf8c`. |

#### P1-13 Placa sin largo máximo
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/dto/SolicitudCancelacion.java:11` |
| Severidad | Baja |
| Por qué es un defecto aquí | La columna es `VARCHAR(6)`; una placa más larga producía un error de base de datos. |
| Corrección | `@Size(max = 6)`. Commit `8bbbf8c`. |

#### P1-14 Las pruebas existentes fijaban los valores erróneos
| Campo | Detalle |
|---|---|
| Archivo y línea | `src/test/.../servicio/CalculadoraDevolucionTest.java:27, 36` |
| Severidad | Alta |
| Por qué es un defecto aquí | Esperaban 2.136.152 y 2.111.786, los valores del código con error. Una prueba que protege el defecto es peor que no tener prueba. |
| Corrección | Ahora esperan 2.138.400 y 2.116.800. Se agregan C-26-0002, C-26-0004, C-26-0005 y C-26-0008, PPD, PTD fuera de la vigencia y el último día. Commit `1b182a4`. |

#### P1-15 Prueba del controlador con el reloj real
| Campo | Detalle |
|---|---|
| Archivo y línea | `src/test/.../web/CancelacionControllerTest.java:22-32` |
| Severidad | Media |
| Por qué es un defecto aquí | El resultado cambiaba según el día en que se ejecutaba, porque la fecha de solicitud es "el día en que el servicio recibe la solicitud". |
| Corrección | `Clock` fijo (2026-11-27), prueba de C-26-0008 con id, fecha efectiva, valor y estado, y `@DirtiesContext` para aislar la base. Commit `8bbbf8c`. |

#### P1-16 No había pruebas de C-26-0002 a C-26-0008
| Campo | Detalle |
|---|---|
| Archivo y línea | `src/test` (el archivo no existía) |
| Severidad | Alta |
| Por qué es un defecto aquí | El enunciado pide que las pruebas cubran esos siete casos con su resultado esperado. |
| Corrección | `CancelacionServiceTest` (Mockito, reloj fijo por caso) cubre C-26-0002 a C-26-0008 y cada corrección. Commit `aa0ccae`. |

Otros defectos que se vieron en la Parte 1 pero pertenecen a la integración, la seguridad o el incidente se registran en las otras partes: la consulta `findAll()` y los índices que faltan (Parte 3); la transacción alrededor de la llamada a PagosRed, el secreto en el repositorio, los datos personales sin proteger y el nivel DEBUG (Parte 2).

### Resultados de los casos del enunciado

| Caso | Esperado | Obtenido |
|---|---|---|
| C-26-0001 | 2.138.400 | 2.138.400 |
| C-26-0002 | 201, valor 0, CERRADA | igual |
| C-26-0003 | 422 | 422 |
| C-26-0004 | fecha efectiva 2026-11-28, 1.755.000, CALCULADA | igual |
| C-26-0005 | 201, valor 0, CERRADA | igual |
| C-26-0006 | fecha efectiva 2026-12-01, 2.116.800, CALCULADA | igual (el código base daba 2.111.786) |
| C-26-0007 | 422 | 422 |
| C-26-0008 | fecha efectiva 2026-12-07, 1.900.000, CALCULADA | igual |

## Parte 2: integración con PagosRed y seguridad

"Log n" sigue siendo la línea del extracto del enunciado. Las líneas son del código base.

#### P2-01 Referencia nueva en cada intento
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:52, 72-74` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | La referencia era un UUID nuevo en cada intento, así que PagosRed no podía detectar que era la misma devolución. Logs 17 y 20: la cancelación C-26-0431 tiene dos referencias y dos transferencias; log 39: 13 cancelaciones con más de una. El enunciado exige como máximo una transferencia por cancelación. |
| Corrección | Referencia fija por cancelación: `DEV` + id sin guiones (por ejemplo `DEVC260431`, máximo 20 caracteres), guardada en `referencia_pago` antes de llamar a PagosRed. Commits `8085280` y `8d11144`. |

#### P2-02 Cabecera Idempotency-Key aleatoria
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:56` |
| Severidad | Alta |
| Por qué es un defecto aquí | No es parte del contrato ("las cabeceras no documentadas se ignoran") y además cambiaba en cada intento: daba falsa seguridad. |
| Corrección | Se eliminó. La idempotencia la da la referencia (PagosRed responde 409 si ya existe). Commit `8085280`. |

#### P2-03 Reintentos con espera dentro de la petición
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:29, 51-69, 88-94` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | Reintentaba 3 veces con `Thread.sleep` tras un timeout o un 504. Un 504 no significa que la transferencia no se creó, así que cada reintento podía crear otra. Además alarga la petición: log 21, 31,2 s, contra el límite de 2 s (p95). |
| Corrección | Sin reintentos ni esperas en la petición. Timeout, 504, 503 o 429 se tratan como "resultado incierto": la cancelación queda `EN_PROCESO` con su referencia y el siguiente POST consulta `GET /v1/transferencias?referencia=` antes de decidir. Commits `8085280` y `8d11144`. |

#### P2-04 Timeouts demasiado largos
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:41-42` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | 5 s de conexión y 30 s de lectura. Con PagosRed a 8 s los días de nómina, la petición pasa los 5 s en que el portal corta y reenvía (logs 11 y 15), y el reenvío creaba otra transferencia. |
| Corrección | 0,5 s de conexión y 1,5 s de lectura, configurables (`pagosred.timeout-conexion`, `pagosred.timeout-lectura`). Commit `8085280`. |

#### P2-05 Un 409 se trataba como error
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:61-62` |
| Severidad | Alta |
| Por qué es un defecto aquí | El contrato dice que un 409 trae la transferencia existente en el cuerpo. Eso es un éxito, pero la cancelación terminaba en FALLIDA. |
| Corrección | Un 409 se toma como confirmación con la transferencia del cuerpo. Commit `8085280`. |

#### P2-06 Un token OAuth nuevo en cada intento
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:55, 77-86` |
| Severidad | Alta |
| Por qué es un defecto aquí | El token dura 30 minutos y el límite es 10 solicitudes por minuto. Log 36: 429 con 14 solicitudes en el último minuto; log 37: una devolución falló por eso. |
| Corrección | El token se guarda en memoria hasta 60 s antes de vencer (método `synchronized`). Un 429 al pedir token se trata como resultado incierto. Commit `8085280`. |

#### P2-07 Respuesta vacía de PagosRed
| Campo | Detalle |
|---|---|
| Archivo y línea | `integracion/PagosRedClient.java:85` |
| Severidad | Media |
| Por qué es un defecto aquí | `respuesta.get(...)` sin revisar nulo: un cuerpo vacío daba `NullPointerException` y un 500. |
| Corrección | Se valida y se lanza `PagosRedException` controlada. Commit `8085280`. |

#### P2-08 Transacción abierta durante la llamada HTTP
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:28` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | `@Transactional` envolvía la llamada a PagosRed: la conexión de base de datos quedaba tomada hasta 31 s. Logs 12 y 16 ("conexión obtenida tras 2,9 s / 3,1 s") y log 25 ("Connection is not available"). |
| Corrección | Sin `@Transactional` en `pagar`. Dos transacciones cortas con `TransactionTemplate` (reservar y guardar el resultado); la llamada HTTP va fuera. Además `spring.jpa.open-in-view: false` y la consulta `buscarConPoliza` con `join fetch`. Commit `8d11144` (y `1571f01` para el ajuste del yml). |

#### P2-09 Sin control de concurrencia en el pago
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:28-57` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | Dos peticiones al mismo tiempo (el portal reenvía a los 5 s, logs 11 y 15) leían CALCULADA y las dos llamaban a PagosRed. |
| Corrección | Reserva atómica con un `UPDATE` condicional (`reservarPago`): pasa de CALCULADA o FALLIDA a EN_PROCESO y guarda la referencia. Solo quien actualiza 1 fila llama a PagosRed. Una cancelación PAGADA devuelve su estado sin pagar de nuevo. Una EN_PROCESO consulta primero por referencia. Commit `8d11144`. |

#### P2-10 Cualquier error marcaba FALLIDA
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:52-55` |
| Severidad | Alta |
| Por qué es un defecto aquí | Ante cualquier fallo quedaba FALLIDA, aunque PagosRed pudo registrar la transferencia. Log 40: 6 cancelaciones FALLIDA con la transferencia EN_PROCESO en PagosRed. |
| Corrección | Solo los errores 400 y 401 dejan FALLIDA. Una FALLIDA se reintenta con la misma referencia y antes se consulta por referencia. Commit `8d11144`. |

#### P2-11 No se validaba que el beneficiario fuera el tomador
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:33-36` |
| Severidad | Alta |
| Por qué es un defecto aquí | "La devolución se paga al tomador de la póliza." Se podía pagar a cualquier cuenta. |
| Corrección | El tipo y número de documento deben coincidir con los del tomador; si no, 422 sin reservar ni llamar a PagosRed. Commit `8d11144`. |

#### P2-12 Datos personales completos en los logs
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:47` |
| Severidad | Bloqueante (seguridad) |
| Por qué es un defecto aquí | Registraba el `TransferenciaRequest` completo: documento y cuenta del beneficiario en claro (log 13). La Ley 1581 de 2012 y el enunciado lo prohíben. |
| Corrección | El log solo lleva id, referencia y valor. Además el `toString` de `TransferenciaRequest`, `Beneficiario` y `Cuenta` enmascara los datos (`****2773`). Commits `8d11144` y `1571f01`. |

#### P2-13 Traza completa de errores de PagosRed en el log
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:53` |
| Severidad | Media |
| Por qué es un defecto aquí | `log.error(..., e)` imprime la traza, que puede incluir el cuerpo de la respuesta de PagosRed. |
| Corrección | Logs de nivel WARN con el estado HTTP o el tipo de excepción, sin cuerpos. Commit `8d11144`. |

#### P2-14 La respuesta mostraba documento y cuenta completos
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/dto/CancelacionRespuesta.java:19-20` |
| Severidad | Alta (seguridad) |
| Por qué es un defecto aquí | El enunciado dice que no aparecen completos en respuestas. |
| Corrección | Se muestran enmascarados: `****` y los últimos 4 dígitos (`DatosSensibles.enmascarar`). Commit `1571f01`. |

#### P2-15 Documento y cuenta sin cifrar en la base
| Campo | Detalle |
|---|---|
| Archivo y línea | `dominio/Cancelacion.java:50, 62`; `schema.sql:35, 39` |
| Severidad | Alta (seguridad) |
| Por qué es un defecto aquí | El enunciado pide que se guarden cifrados. Un respaldo o una réplica de la base expondría los datos. |
| Corrección | `CifradoDatosConverter`: AES-GCM del JDK (IV aleatorio de 12 bytes, Base64) declarado en `src/main/resources/META-INF/orm.xml` (antes, con `@Convert` en la entidad). La clase está en `infrastructure/adapter/out/persistence`. Las columnas pasan a `VARCHAR(128)`. La clave viene de la variable `CANCELACIONES_CLAVE_CIFRADO`, sin valor por defecto: sin la variable el servicio no arranca (salvo en el perfil `local`). Commit `1571f01`. |

#### P2-16 Secreto de PagosRed en el repositorio
| Campo | Detalle |
|---|---|
| Archivo y línea | `resources/application.yml:26` |
| Severidad | Bloqueante (seguridad) |
| Por qué es un defecto aquí | El `client-secret` de producción estaba escrito en el archivo. "Ningún secreto queda en el repositorio." |
| Corrección | `client-secret: ${PAGOSRED_CLIENT_SECRET:}`. **No corregido del todo:** el valor ya quedó publicado en la historia del repositorio (commit `15ea8ff`) y no se reescribe la historia. Hay que **rotar el secreto en PagosRed** (acción de quien lo administra). Commit `1571f01`. |

#### P2-17 Nivel DEBUG en la configuración principal
| Campo | Detalle |
|---|---|
| Archivo y línea | `resources/application.yml:36` |
| Severidad | Baja |
| Por qué es un defecto aquí | `co.cordillera: DEBUG` llena los logs de detalle y aumenta el riesgo de escribir datos sensibles. |
| Corrección | Nivel INFO. El `X-Request-Id` se agrega al patrón del log. Commit `1571f01`. |

#### P2-18 X-Request-Id no se registraba
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/CancelacionController.java:35-38` |
| Severidad | Baja |
| Por qué es un defecto aquí | Sin el identificador no se puede relacionar el envío con el reenvío del portal. |
| Corrección | Se lee la cabecera (opcional), solo se acepta si cumple `[A-Za-z0-9-]{1,64}` (evita meter saltos de línea en el log) y va al MDC. No se usa como llave de idempotencia. Commit `1571f01`. |

#### P2-19 El simulador no tenía límite de tokens
| Campo | Detalle |
|---|---|
| Archivo y línea | `simulador/PagosRedSimuladorController.java:30-33` |
| Severidad | Alta |
| Por qué es un defecto aquí | No reproducía el 429 con `Retry-After` del contrato, así que nunca se habría visto el defecto P2-06. |
| Corrección | La 11.ª solicitud de token en 60 s responde 429 con `Retry-After: 60`. Commit `f96eb20`. |

#### P2-20 El simulador no reproducía el contrato de transferencias
| Campo | Detalle |
|---|---|
| Archivo y línea | `simulador/PagosRedSimuladorController.java:35-46` |
| Severidad | Alta |
| Por qué es un defecto aquí | Creaba siempre una transferencia nueva: no devolvía 409 con la existente, ni 400, ni 401 sin token, y no permitía probar un 504 ni una respuesta lenta. |
| Corrección | Transferencias guardadas por referencia (409 con la existente), 400 si falta la referencia o supera 20 caracteres, 401 sin token Bearer. Para pruebas: una referencia que empieza por `T504` registra la transferencia y responde 504; una que empieza por `TLEN` la registra y tarda 3 s. Commit `f96eb20`. |

#### P2-21 El simulador estaba activo en cualquier entorno
| Campo | Detalle |
|---|---|
| Archivo y línea | `simulador/PagosRedSimuladorController.java:23-24` |
| Severidad | Media (seguridad) |
| Por qué es un defecto aquí | El enunciado dice "activo en local". En producción emitiría tokens y registraría transferencias falsas. |
| Corrección | `@Profile("local")`. `bootRun` activa ese perfil y las pruebas también (`src/test/resources/config/application.yml`). Commit `f96eb20`. |

#### P2-22 `.gitignore` sin archivos de secretos
| Campo | Detalle |
|---|---|
| Archivo y línea | `.gitignore` |
| Severidad | Baja (seguridad) |
| Por qué es un defecto aquí | No excluía `.env`, `*.pem`, `*.key`, `*.p12` ni `*.jks`: un descuido podía subir un secreto. |
| Corrección | Patrones agregados. Commit `1571f01`. |

#### P2-23 No había prueba de contrato ni pruebas de DevolucionService
| Campo | Detalle |
|---|---|
| Archivo y línea | `src/test` (no existían) |
| Severidad | Alta |
| Por qué es un defecto aquí | El enunciado pide una prueba de contrato de PagosRed y que la idempotencia esté demostrada. |
| Corrección | `PagosRedContratoTest` (10 pruebas, cliente real contra el simulador), `DevolucionServiceTest` (12), `DevolucionFlujoTest` (3) y `CifradoDatosConverterTest` (4). Commits `8d11144` y `68cf8d2` (cifrado en `1571f01`). |

#### P2-24 Campos de la devolución sin largo máximo
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/dto/SolicitudDevolucion.java:12-23` |
| Severidad | Baja |
| Por qué es un defecto aquí | Un valor más largo que su columna producía un 500 en vez de un 400. |
| Corrección | `@Size` acorde a cada columna. Commit `1571f01`. |

### Riesgos que quedan de la Parte 2 (no son defectos de código)

- Un reenvío usa el beneficiario y la cuenta de la solicitud actual, no los guardados. El beneficiario se valida contra el tomador, pero si cambia la cuenta se usaría la nueva cuando PagosRed todavía no tiene la transferencia. Es un hallazgo de severidad media sin corregir: cambiarlo habría exigido una regla de negocio que el enunciado no define.
- `poliza.tomador_documento` sigue en claro en la base (el enunciado habla del documento y la cuenta del beneficiario).
- La clave de cifrado de prueba del perfil `local` es pública y no productiva. No hay rotación de la clave de cifrado.
- Una cancelación EN_PROCESO solo se reconcilia cuando alguien vuelve a llamar al POST de devolución; no hay un proceso programado.

### Revisión de seguridad final

#### H-2 El manejador general convierte 404, 405 y 415 en 500
| Campo | Detalle |
|---|---|
| Archivo y línea | `ManejadorErrores.java:48-53` |
| Severidad | Baja |
| Por qué es un defecto aquí | Una ruta inexistente, un método no permitido o un tipo de contenido no soportado caen en el manejador general y responden 500 `Error interno` en vez de 404, 405 o 415. |
| Corrección | No corregido: por falta de tiempo. Hay que agregar manejadores para esas excepciones. |

#### H-3 Parámetros de ruta sin `@Pattern` ni `@Size`
| Campo | Detalle |
|---|---|
| Archivo y línea | Controladores de cancelaciones, devolución y consulta por póliza (parámetros de ruta `id` y `numero`) |
| Severidad | Baja |
| Por qué es un defecto aquí | Los parámetros de ruta no validan formato ni largo máximo. |
| Corrección | No corregido: por falta de tiempo. Agregar `@Pattern` y `@Size` a esos parámetros. |

## Parte 3

Las líneas son las del código base (`15ea8ff`). Los hallazgos P3-06 y P3-07 también son del incidente: se corrigieron en la Parte 2 y se repiten aquí porque forman parte de la cadena causal (ver `INCIDENTE.md`).

#### P3-01 La consulta por póliza cargaba toda la tabla
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/ConsultaCancelacionesService.java:24-30` |
| Severidad | Bloqueante |
| Por qué es un defecto aquí | `findAll()` lee toda la tabla y el filtro y el orden se hacen en memoria. Con 2 millones de filas agota la memoria (logs 07, 26 y 27) e incumple "p95 menor que 600 ms con 25 consultas concurrentes y 2 millones de filas" (§6). Es la causa raíz del incidente. |
| Corrección | Consulta filtrada por póliza y rango, con proyección directa a `CancelacionResumenVista` (`CancelacionJpaRepository.resumenPorPoliza`, líneas 34-43). Pruebas: `ConsultaCancelacionesServiceTest` y la prueba de rendimiento (p95 de 530 ms después de la reorganización hexagonal; 424 ms antes). Commit `ed93617`; medición en `eff58f1`. |

#### P3-02 N+1 por relaciones perezosas
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/ConsultaCancelacionesService.java:25` y `:29`, con `dominio/Cancelacion.java:23` y `dominio/Vehiculo.java:21` |
| Severidad | Alta |
| Por qué es un defecto aquí | Recorrer vehículo y póliza (relaciones `LAZY`) hace una consulta por cada uno: 509.193 consultas en una sola petición (log 07). |
| Corrección | La proyección lee todo con un solo `join`. Commit `ed93617`. |

#### P3-03 Sin índices para filtrar
| Campo | Detalle |
|---|---|
| Archivo y línea | `schema.sql:15-41` |
| Severidad | Alta |
| Por qué es un defecto aquí | No había índices en `vehiculo.poliza_numero` ni en `cancelacion` por placa y fecha: cualquier filtro recorría toda la tabla. |
| Corrección | `idx_vehiculo_poliza` e `idx_cancelacion_placa_fecha_solicitud` (`schema.sql:45-46`). Commit `ed93617`. |

#### P3-04 Sin límite de consultas concurrentes
| Campo | Detalle |
|---|---|
| Archivo y línea | `web/PolizaController.java:30` y `application.yml:9` (pool de 10) |
| Severidad | Alta |
| Por qué es un defecto aquí | Las consultas podían ocupar las 10 conexiones y dejar sin servicio a las devoluciones (logs 10 y 25). El enunciado dice que una consulta no puede dejar sin servicio a las devoluciones (§6). |
| Corrección | `LimiteConsultasConcurrentes` (usado en `ConsultaCancelacionesService:25`): 5 consultas por réplica y 1 s de espera; si se excede, 503 con `Retry-After: 1`. Pruebas: `LimiteConsultasConcurrentesTest` y `PolizaControllerTest`. Commit `2fc7a5d`. |

#### P3-05 Transacción larga en la consulta
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/ConsultaCancelacionesService.java:22` |
| Severidad | Media |
| Por qué es un defecto aquí | `@Transactional(readOnly = true)` retenía una conexión durante todo el procesamiento en memoria, que duraba segundos. |
| Corrección | Se quitó: la consulta usa la transacción corta de solo lectura del repositorio. Commit `ed93617`. |

#### P3-06 Conexión retenida durante la llamada a PagosRed
| Campo | Detalle |
|---|---|
| Archivo y línea | `servicio/DevolucionService.java:28` y `:49` |
| Severidad | Alta |
| Por qué es un defecto aquí | La transacción mantenía una conexión durante la llamada HTTP a PagosRed, de hasta 8 s (logs 12, 16 y 21). Agravó el agotamiento del pool. |
| Corrección | Corregido en la Parte 2: reserva atómica corta y llamada fuera de la transacción, sin reintentos. Commit `8d11144`. |

#### P3-07 Open Session In View activo
| Campo | Detalle |
|---|---|
| Archivo y línea | `application.yml` (no definía `spring.jpa.open-in-view`) |
| Severidad | Media |
| Por qué es un defecto aquí | Spring Boot lo deja activo por defecto: cada petición retenía la conexión hasta escribir la respuesta. |
| Corrección | Corregido en la Parte 2: `spring.jpa.open-in-view: false`. Commit `1571f01`. |

La acción de operación de las 08:52 (subir memoria, pool y réplicas) no es un defecto del código: está explicada en `INCIDENTE.md`.
