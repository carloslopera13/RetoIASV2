# Registro de decisiones — DS-BE-20261212-lluk
Inicio: 20:10 · Fin de la Parte 1: 20:35 · Fin: 22:17 (se excedió el límite de 22:10 por la decisión del usuario de migrar a WebFlux)

## Supuestos
| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-1 | Los días de vigencia se cuentan con ambos extremos: hasta − desde + 1 | El glosario dice que "ambos días cuentan" y con eso C-26-0001 da 2.138.400, igual al cálculo manual | Cambiaría la fórmula de `CalculadoraDevolucion` y todos los valores esperados de las pruebas |
| S-2 | El filtro `desde`/`hasta` de `GET /polizas/{numero}/cancelaciones` se aplica a `fecha_solicitud`, con ambos extremos incluidos | El contrato no lo precisa y era el comportamiento del código | Cambiaría la consulta y el índice (se usaría `fecha_efectiva`) |
| S-3 | La fecha de solicitud es el día del reloj del servicio, no un dato que envía el cliente | El enunciado: "es el día en que el servicio recibe la solicitud" | Habría que agregar el campo al cuerpo y validarlo |
| S-4 | Un vehículo se identifica por su placa y su vigencia es la de su póliza | Es lo que dicen los datos de ejemplo (la placa es la llave) | Cambiaría la restricción única de `cancelacion` |
| S-5 | `tomador_documento` de la póliza (por ejemplo `NIT 890912773`) es el documento del beneficiario esperado, comparado como tipo + espacio + número | Así está guardado en `data.sql` | Habría que guardar tipo y número en columnas separadas |
| S-6 | PagosRed devuelve `EN_PROCESO` al crear y eso significa "aceptada": si trae `id_transferencia`, la cancelación queda `PAGADA` | Se conserva el significado que ya tenía el código | Habría que esperar a un estado final de PagosRed y reconciliar con un proceso programado |
| S-7 | El servicio corre con la hora y el reloj de la máquina (zona del sistema) | El enunciado no define la zona horaria | Habría que fijar la zona de Colombia en el `Clock` |
| S-8 | El simulador solo existe en el perfil `local` y no necesita validar el secreto del cliente | El enunciado dice "activo en local" y no pide autenticación real | Habría que validar `client_id` y `client_secret` en el simulador |
| S-9 | Las horas de inicio (20:10) y fin de la Parte 1 (20:35) las da el usuario; la de fin se completa al cerrar | Lo pide el enunciado (§1) | — |

## Decisiones

### D-000 Stack: se conserva el del código base
- **Tema:** stack
- **Contexto:** hay que elegir con qué tecnología se corrige el servicio. El enunciado dice "Se conservan Java 21 y Spring Boot 3" y "No se espera … reescribir el servicio desde cero".
- **Alternativas consideradas:** (1) Conservar Java 21, Spring Boot 3.3.5, MVC, JPA, H2 y Gradle: pro, se corrige lo que hay y la revisión se concentra en los defectos; contra, es bloqueante (cada petición ocupa un hilo). (2) Migrar a WebFlux y R2DBC: pro, no bloquea hilos; contra, es reescribir el servicio y cambia todas las pruebas, justo lo que el enunciado dice que no se espera. (3) Subir a Spring Boot 4: contra, viola "Spring Boot 3".
- **Decisión:** Java 21, Spring Boot 3.3.5, Spring MVC, Spring Data JPA, H2 en memoria, Gradle 8.10.2 (wrapper), JUnit 5, Mockito y AssertJ. Sin WebFlux y sin R2DBC.
- **Por qué:** es una restricción explícita del enunciado (§1 y §6) y los defectos estaban en la lógica, no en el modelo de hilos.
- **Consecuencias y trade-offs:** gano alcance acotado y cambios pequeños y revisables. Acepto que MVC bloquea un hilo por petición: por eso la llamada a PagosRed lleva timeouts cortos y el acceso a base de datos se limita (D-09, D-12).
- **Dónde se ve:** `build.gradle`; todo el repositorio desde el commit `15ea8ff`.
- **Nota:** reemplazado totalmente por D-30: el stack actual es WebFlux, R2DBC y WebClient.

### D-01 Días de vigencia = hasta − desde + 1
- **Tema:** diseño
- **Contexto:** el código calculaba 364 días para una vigencia de 365; C-26-0001 no coincidía con el cálculo manual.
- **Alternativas consideradas:** (1) Contar ambos extremos (+1): pro, lo dice el glosario y reproduce 2.138.400; contra, hay que cambiar el cálculo y las pruebas. (2) Dejar `DAYS.between` sin +1: pro, no toca nada; contra, da 2.136.152 y no cuadra.
- **Decisión:** días de vigencia = `ChronoUnit.DAYS.between(desde, hasta) + 1`.
- **Por qué:** "Vigencia: … ambos días cuentan" y el cálculo manual del área técnica coincide exactamente.
- **Consecuencias y trade-offs:** las devoluciones cuadran con el área técnica. Gasto: reescribir los valores esperados de las pruebas.
- **Dónde se ve:** `domain/service/CalculadoraDevolucion.java`, `CalculadoraDevolucionTest`; commit `1b182a4`.

### D-02 Truncar una sola vez, con enteros
- **Tema:** diseño
- **Contexto:** el código usaba `double` y `Math.round`, que redondea; el glosario dice que las fracciones se descartan.
- **Alternativas consideradas:** (1) `long` con una sola división entera al final (`prima × (dv − dc) × (9 o 10) ÷ (dv × 10)`): pro, sin errores de coma flotante y simple; contra, hay que cuidar el orden de las operaciones. (2) `BigDecimal`: pro, exacto; contra, más código sin ganancia aquí. (3) Truncar la prima no devengada y luego la retención: pro, más cercano a "calcular por pasos"; contra, puede diferir en un peso del cálculo directo.
- **Decisión:** aritmética entera con un solo truncamiento al final.
- **Por qué:** "las fracciones se descartan" se cumple en un solo punto y los montos (millones) caben en `long` sin riesgo. En los ocho casos del enunciado, las tres formas dan el mismo resultado.
- **Consecuencias y trade-offs:** código corto y fácil de defender. Si el negocio quisiera truncar por pasos, habría que cambiarlo.
- **Dónde se ve:** `domain/service/CalculadoraDevolucion.java`; commit `1b182a4`.

### D-03 Días corridos sin incluir la fecha efectiva
- **Tema:** diseño
- **Contexto:** hay que decidir si el día de la fecha efectiva cuenta como devengado.
- **Alternativas consideradas:** (1) Días corridos = días entre `vigencia_desde` y la fecha efectiva, sin incluirla: pro, es la lectura literal; contra, ninguna. (2) Incluir la fecha efectiva: pro, ninguno según el texto; contra, contradice "desde ese día el vehículo deja de estar asegurado".
- **Decisión:** días corridos = `DAYS.between(vigencia_desde, fecha_efectiva)`.
- **Por qué:** "Días corridos: días de la vigencia anteriores a la fecha efectiva". Con esto C-26-0001 da 101 días corridos y el valor esperado.
- **Consecuencias y trade-offs:** coincide con el cálculo manual; sin deuda.
- **Dónde se ve:** `domain/service/CalculadoraDevolucion.java`; commit `1b182a4`.

### D-04 Devolución de 0: estado CERRADA
- **Tema:** diseño
- **Contexto:** "Una devolución de 0 cierra la cancelación sin transferencia" (C-26-0002 y C-26-0005 con pérdida total). El código dejaba la cancelación en CALCULADA y se podía pagar 0.
- **Alternativas consideradas:** (1) Nuevo valor `CERRADA` en el enum: pro, el estado dice la verdad y la regla es clara; contra, un estado más que manejar. (2) Dejarla CALCULADA con valor 0 y validar el 0 al pagar: pro, sin estado nuevo; contra, el estado no dice que está cerrada y hay que recordar la validación en cada lugar.
- **Decisión:** `CERRADA` (valor del enum, no una entidad). El constructor de `Cancelacion` la asigna si el valor es 0. Un POST de devolución sobre una cancelación cerrada responde 422 sin llamar a PagosRed.
- **Por qué:** el enunciado habla de "cerrar" la cancelación.
- **Consecuencias y trade-offs:** el estado es explícito y las consultas lo muestran. Se confirmó con el usuario.
- **Dónde se ve:** `domain/model/EstadoCancelacion.java`, `domain/model/Cancelacion.java`, `application/service/DevolucionService.java`; commit `aa0ccae`.

### D-05 Revocación: se ignora la fecha efectiva enviada
- **Tema:** diseño
- **Contexto:** en la revocación la fecha efectiva es la solicitud + 10 días por ley, pero el campo `fecha_efectiva` es opcional y llega en el cuerpo.
- **Alternativas consideradas:** (1) Ignorar la fecha enviada y usar solicitud + 10: pro, la ley fija la fecha y el cliente no se equivoca; contra, no avisa al cliente que su fecha se ignoró. (2) Responder 422 si llega una fecha distinta: pro, más estricto; contra, el campo es opcional y solo tiene sentido para el tomador, así que rechazar sería un error del contrato.
- **Decisión:** se ignora la fecha enviada.
- **Por qué:** "Por revocación de la aseguradora es 10 días calendario después de la fecha de solicitud". Confirmado con el usuario.
- **Consecuencias y trade-offs:** comportamiento simple y seguro. Un cliente podría creer que su fecha se usó; se ve en la respuesta, que trae la `fecha_efectiva` real.
- **Dónde se ve:** `application/service/CancelacionService.java`, `CancelacionServiceTest` (C-26-0004 y C-26-0008); commit `aa0ccae`.

### D-06 Placa inexistente: 422
- **Tema:** diseño
- **Contexto:** el código respondía 404 si la placa no existía, pero el contrato de `POST /cancelaciones` solo define 201, 422 y 400.
- **Alternativas consideradas:** (1) 422: pro, es "la cancelación no procede" y está en el contrato; contra, cambia el código existente. (2) 404 (lo que hacía el código): pro, semánticamente "no encontrado"; contra, no está en el contrato del endpoint.
- **Decisión:** 422 con `ReglaNegocioException`.
- **Por qué:** el contrato es el que usan los portales. Confirmado con el usuario.
- **Consecuencias y trade-offs:** respeta el contrato. Un portal no distingue "placa mal escrita" de otras razones salvo por el mensaje.
- **Dónde se ve:** `application/service/CancelacionService.java`; commit `aa0ccae`.

### D-07 El filtro del GET es sobre fecha de solicitud
- **Tema:** diseño
- **Contexto:** `desde` y `hasta` del GET no dicen sobre qué fecha filtran.
- **Alternativas consideradas:** (1) `fecha_solicitud`, inclusivo: pro, se conserva el comportamiento actual y no rompe a los portales; contra, para una flota puede interesar la fecha efectiva. (2) `fecha_efectiva`: pro, útil para vigencias; contra, cambia el comportamiento sin que el contrato lo pida.
- **Decisión:** `fecha_solicitud`, con ambos extremos incluidos.
- **Por qué:** "lectura literal": no se cambia lo que el contrato no pide cambiar.
- **Consecuencias y trade-offs:** sin riesgo de regresión; el índice de la consulta se alinea con esta fecha (Parte 3).
- **Dónde se ve:** `application/service/ConsultaCancelacionesService.java`, `infrastructure/adapter/in/web/PolizaController.java`.

### D-08 Referencia de pago determinista por cancelación
- **Tema:** patrón
- **Contexto:** el código generaba una referencia aleatoria nueva por intento; PagosRed no podía detectar duplicados y hubo 13 cancelaciones con más de una transferencia (logs 17, 20 y 39).
- **Alternativas consideradas:** (1) `DEV` + id de la cancelación sin guiones (`DEVC260431`), guardada antes de llamar: pro, la llave es la cancelación y el enunciado exige una transferencia por cancelación; contra, solo sirve mientras la cancelación sea la unidad de pago. (2) UUID nuevo por intento (código original): pro, ninguno; contra, es la causa del defecto. (3) Usar `X-Request-Id` como referencia: pro, viene del portal; contra, no cabe siempre en 20 caracteres y es "una por operación", no "una por cancelación".
- **Decisión:** referencia = `DEV` + id sin guiones (10 caracteres), guardada en `referencia_pago` en la reserva, antes de llamar a PagosRed.
- **Por qué:** con una referencia estable, PagosRed responde 409 con la transferencia existente si se repite y se puede consultar con `GET ?referencia=`. Confirmado con el usuario.
- **Consecuencias y trade-offs:** idempotencia sin estado extra. Si el id cambiara de formato, habría que revisar el largo máximo de 20.
- **Dónde se ve:** `application/service/DevolucionService.java` (`referenciaDe`), `infrastructure/adapter/out/pagosred/PagosRedClient.java`; commits `8085280` y `8d11144`.

### D-09 Timeout corto y resultado incierto en vez de reintentos
- **Tema:** rendimiento
- **Contexto:** el código reintentaba 3 veces con `Thread.sleep` (log 21: 31,2 s) y PagosRed tarda 8 s en nómina. El requisito es p95 < 2 s y los portales cortan a los 5 s y reenvían.
- **Alternativas consideradas:** (1) Timeout de lectura de 1,5 s, sin reintentos; si no hay confirmación, `EN_PROCESO` con la referencia y reconciliar con `GET ?referencia` en el siguiente POST: pro, cumple los 2 s y no duplica; contra, el pago puede quedar `EN_PROCESO` hasta que alguien reenvíe. (2) Reintentos con espera dentro de la petición (código original): pro, ninguno aquí; contra, 31 s y duplicados. (3) Procesamiento asíncrono con una cola: pro, desacopla del tiempo de PagosRed; contra, agrega infraestructura que el enunciado no pide.
- **Decisión:** timeout de conexión de 0,5 s y de lectura de 1,5 s, sin reintentos. Un timeout, un 504, un 503 o un 429 dejan la cancelación `EN_PROCESO`.
- **Por qué:** un 504 no significa que la transferencia no se creó, y los días de nómina PagosRed tarda 8 s: no se puede esperar. Confirmado con el usuario.
- **Consecuencias y trade-offs:** respuesta rápida y sin duplicados. Deuda: no hay un proceso que reconcilie solo las `EN_PROCESO` (ver "Lo que dejé fuera").
- **Dónde se ve:** `infrastructure/adapter/out/pagosred/PagosRedClient.java`, `application.yml` (`pagosred.timeout-*`); commit `8085280`.

### D-10 El beneficiario debe ser el tomador
- **Tema:** diseño
- **Contexto:** "la devolución se paga al tomador de la póliza", pero el código aceptaba cualquier beneficiario.
- **Alternativas consideradas:** (1) Validar tipo y número de documento contra el tomador y responder 422 si no coinciden: pro, evita pagos a cuentas ajenas; contra, no permite pagar a un tercero autorizado. (2) Aceptar cualquier beneficiario: pro, flexible; contra, riesgo de fraude y contradice el glosario.
- **Decisión:** validar contra `poliza.tomador_documento`; 422 sin reservar ni llamar a PagosRed.
- **Por qué:** lo dice el glosario (§4.3). Confirmado con el usuario.
- **Consecuencias y trade-offs:** más seguridad. Si el negocio autoriza terceros, habría que agregar esa regla.
- **Dónde se ve:** `application/service/DevolucionService.java` (`validarBeneficiarioEsTomador`); commit `8d11144`.

### D-11 Cifrado AES-GCM con un conversor de JPA
- **Tema:** seguridad
- **Contexto:** el documento y la cuenta del beneficiario deben guardarse cifrados (§6, Ley 1581).
- **Alternativas consideradas:** (1) `AttributeConverter` de JPA con AES-GCM del JDK y clave en una variable de entorno: pro, sin dependencias nuevas y funciona igual en H2 y PostgreSQL; contra, la clave la gestiona el despliegue y no hay rotación. (2) `pgcrypto` en PostgreSQL: pro, cifra en la base; contra, no funciona en H2 (las pruebas) y la clave viaja en las consultas. (3) Jasypt: pro, listo para usar; contra, dependencia nueva para algo que el JDK ya hace.
- **Decisión:** `CifradoDatosConverter` (AES-GCM, IV aleatorio de 12 bytes, Base64) declarado en `META-INF/orm.xml` para `beneficiario_documento` y `cuenta_numero` (antes, con `@Convert`; ver D-28); clave en `CANCELACIONES_CLAVE_CIFRADO`; las respuestas y los logs enmascaran con `****` y los últimos 4.
- **Por qué:** se cumple el requisito sin dependencias nuevas y es portable. Confirmado con el usuario.
- **Consecuencias y trade-offs:** datos protegidos en la base. Quedan fuera `poliza.tomador_documento` (en claro) y la rotación de la clave.
- **Dónde se ve:** `infrastructure/adapter/out/persistence/CifradoDatosConverter.java`, `domain/model/Cancelacion.java`, `domain/model/DatosSensibles.java`, `CifradoDatosConverterTest`; commit `1571f01`.

### D-12 Causa raíz del incidente: consulta filtrada y aislada
- **Tema:** rendimiento
- **Contexto:** el incidente del 30 de noviembre lo causó `ConsultaCancelacionesService.porPoliza`, que cargaba toda la tabla con `findAll()`.
- **Alternativas consideradas:** (1) Subir el pool o la memoria: pro, no toca código; contra, es lo que hizo operación a las 08:52 y empeoró todo (120 conexiones posibles contra 100 de la base, y el consumo crece con la tabla, no con la memoria). (2) Paginar el GET: pro, respuestas más pequeñas; contra, cambia el contrato de la sección 4.2 y no arregla el `findAll()`. (3) Un pool de conexiones separado para las consultas: pro, aísla las devoluciones; contra, más configuración, más conexiones contra el límite de 100 y la consulta seguiría leyendo toda la tabla. (4) Consulta filtrada con proyección e índices, más un límite de consultas concurrentes: pro, ataca la causa y protege a las devoluciones; contra, el límite puede responder 503 en picos.
- **Decisión:** `CancelacionJpaRepository.resumenPorPoliza`: una consulta JPQL con filtro por póliza y rango de fechas, orden por `fecha_solicitud` e `id` y proyección directa a `CancelacionResumenVista`. Dos índices en `schema.sql`. Un semáforo (`LimiteConsultasConcurrentes`): 5 consultas por réplica y 1 s de espera; si se excede, 503 con `Retry-After: 1`. El pool se queda en 10 por réplica (2 × 10 = 20 de las 100 conexiones).
- **Por qué:** la causa era cargar toda la tabla (logs 07 y 26). Con la consulta en la base ya no hay nada que cargar, y con el límite siempre quedan 5 conexiones para las devoluciones, que es lo que exige §6.
- **Consecuencias y trade-offs:** el p95 pasó a 424 ms con 2 millones de filas (530 ms después de la reorganización hexagonal, D-27). En picos algunas consultas reciben 503 y el cliente debe reintentar (riesgo R-10). Decisiones menores del desarrollador: ante empate de fecha se ordena por `id` (el código base no definía el orden); si la póliza no existe se responde `200 []`, igual que antes; el límite se aplica en `ConsultaCancelacionesService` (antes, en el controlador), fuera de la transacción, para pedir el permiso antes de tomar una conexión.
- **Dónde se ve:** `infrastructure/adapter/out/persistence/CancelacionJpaRepository.java`, `application/service/ConsultaCancelacionesService.java`, `application/service/LimiteConsultasConcurrentes.java`, `infrastructure/adapter/in/web/PolizaController.java`, `infrastructure/adapter/in/web/ManejadorErrores.java`, `schema.sql`, `application.yml`; commits `ed93617` (causa raíz) y `2fc7a5d` (límite). Detalle en `INCIDENTE.md`.

### D-13 Endpoint más exigido y cómo se mide
- **Tema:** pruebas
- **Contexto:** hay que medir el endpoint más exigido contra la sección 6. El que lo es: `GET /polizas/{numero}/cancelaciones` (25 consultas concurrentes, 15.000 filas, 2 millones en la tabla).
- **Alternativas consideradas:** (1) Una prueba JUnit etiquetada `rendimiento` con `@SpringBootTest` y el cliente HTTP del JDK: pro, sin dependencias nuevas y se ejecuta con Gradle; contra, es una medición sencilla (una máquina, H2). (2) JMeter o Gatling: pro, herramientas hechas para esto; contra, dependencia o herramienta externa y más configuración. (3) Un script aparte (por ejemplo `curl` en un ciclo): pro, rápido; contra, no se ejecuta con el build ni afirma el resultado. (4) Medir el POST de devolución: pro, es el más crítico para el negocio; contra, el enunciado define el presupuesto de 600 ms para la consulta y fue la que causó el incidente.
- **Decisión:** `ConsultaCancelacionesRendimientoTest`, con `@Tag("rendimiento")`. La tarea `test` la excluye y se corre con `./gradlew rendimiento`. Carga 2.000.001 filas en H2 con SQL masivo (flota de 4.500 vehículos y 15.000 cancelaciones), hace 3 rondas de calentamiento y mide 8 rondas de 25 peticiones concurrentes. Afirma que todas las respuestas son 200 y que el p95 es menor que 600 ms. Resultado: p50 298 ms, **p95 424 ms**, máximo 485 ms, sin respuestas 503.
- **Por qué:** es el endpoint con más datos (15.000 filas por respuesta) y el del incidente. No agrega dependencias.
- **Consecuencias y trade-offs:** la medición es repetible por cualquiera con un comando y no alarga `./gradlew test`. A cambio, tarda cerca de 1 minuto y necesita unos 3 GB de memoria. Solo mide lo que se describe en "Lo que no probé".
- **Dónde se ve:** `src/test/java/co/cordillera/cancelaciones/rendimiento/ConsultaCancelacionesRendimientoTest.java`, `build.gradle` (tarea `rendimiento`); commit `eff58f1`. Resultado y límites en `RIESGOS.md`.

### D-14 Prueba de contrato contra el simulador
- **Tema:** pruebas
- **Contexto:** el enunciado pide ajustar el simulador al contrato de PagosRed y una prueba de contrato.
- **Alternativas consideradas:** (1) `@SpringBootTest` con puerto aleatorio: el `PagosRedClient` real contra el simulador ajustado: pro, sin dependencias nuevas y prueba el cliente HTTP de verdad; contra, el simulador es nuestro, no el de PagosRed, así que prueba lo que entendimos del contrato. (2) Spring Cloud Contract o Pact: pro, contratos formales; contra, dependencia y herramientas que no se piden. (3) WireMock: pro, controla las respuestas; contra, dependencia nueva y duplica el simulador que hay que ajustar.
- **Decisión:** `PagosRedContratoTest`, con 10 pruebas: token, 201, 409, 504, timeout, lista vacía, token único, 429, 401 y referencia mayor a 20.
- **Por qué:** el enunciado pide ajustar el simulador; así el simulador se usa y se prueba a la vez.
- **Consecuencias y trade-offs:** cero dependencias nuevas. No se prueba contra el PagosRed real.
- **Dónde se ve:** `src/test/.../infrastructure/adapter/out/pagosred/PagosRedContratoTest.java`, `infrastructure/simulador/PagosRedSimuladorController.java`; commits `f96eb20` y `68cf8d2`.

### D-15 El secreto de PagosRed sale del repositorio
- **Tema:** seguridad
- **Contexto:** `application.yml` traía el `client-secret` de producción en claro.
- **Alternativas consideradas:** (1) Variable de entorno `PAGOSRED_CLIENT_SECRET` sin valor real por defecto: pro, el secreto sale del repositorio; contra, el despliegue debe definirla. (2) Dejarlo en el yml: contra, viola "Ningún secreto queda en el repositorio". (3) Reescribir la historia para borrarlo: pro, lo quita del pasado; contra, no sirve (el valor ya se publicó y hay que rotarlo igual) y reescribir historia publicada es riesgoso.
- **Decisión:** `client-secret: ${PAGOSRED_CLIENT_SECRET:}`; el simulador no lo valida. Además se agregan patrones de secretos al `.gitignore`.
- **Por qué:** es lo que pide §6. Confirmado con el usuario.
- **Consecuencias y trade-offs:** el valor viejo sigue en la historia (commit `15ea8ff`): hay que rotarlo en PagosRed (D-25).
- **Dónde se ve:** `src/main/resources/application.yml`, `.gitignore`; commit `1571f01`.

### D-16 Reserva atómica del pago
- **Tema:** patrón
- **Contexto:** dos peticiones simultáneas (el portal reenvía a los 5 s) leían CALCULADA y las dos llamaban a PagosRed.
- **Alternativas consideradas:** (1) `UPDATE` condicional (CALCULADA o FALLIDA → EN_PROCESO, guardando la referencia) en una transacción corta, antes de llamar: pro, no mantiene conexiones durante la llamada HTTP y el ganador es atómico; contra, hay que leer el estado actual cuando se pierde la carrera. (2) `@Version` (bloqueo optimista): pro, estándar de JPA; contra, el perdedor falla y hay que reintentar. (3) Bloqueo pesimista mantenido durante la llamada: pro, simple de entender; contra, mantiene la conexión durante la llamada HTTP, que es el defecto que causó el agotamiento del pool.
- **Decisión:** `CancelacionJpaRepository.reservarPago` (`UPDATE ... WHERE id = :id AND estado IN (CALCULADA, FALLIDA)`).
- **Por qué:** solo quien actualiza 1 fila llama a PagosRed. Confirmado con el usuario.
- **Consecuencias y trade-offs:** sin dobles pagos ante concurrencia y sin conexiones retenidas. Quien pierde la carrera devuelve el estado actual.
- **Dónde se ve:** `infrastructure/adapter/out/persistence/CancelacionJpaRepository.java`, `application/service/DevolucionService.java`, `DevolucionServiceTest`; commit `8d11144`.

### D-17 Estado EN_PROCESO
- **Tema:** diseño
- **Contexto:** cuando PagosRed no confirma (504, timeout) o no hay respuesta, la cancelación no está pagada ni fallida.
- **Alternativas consideradas:** (1) Nuevo estado `EN_PROCESO`; con `id_transferencia` recibido se pasa a `PAGADA`: pro, refleja la realidad y habilita la reconciliación; contra, un estado más. (2) Solo `PAGADA` y `FALLIDA`: pro, menos estados; contra, un 504 obligaría a decir "falló" aunque la transferencia exista (log 40).
- **Decisión:** `EN_PROCESO` en el enum, respuesta "estado del pago" con la referencia; `PAGADA` cuando PagosRed devuelve `id_transferencia`. Confirmado con el usuario.
- **Por qué:** PagosRed responde `EN_PROCESO` al crear, y la cancelación debe reflejar la incertidumbre.
- **Consecuencias y trade-offs:** estados más honestos. Hay cancelaciones que quedan `EN_PROCESO` hasta un reenvío.
- **Dónde se ve:** `domain/model/EstadoCancelacion.java`, `application/service/DevolucionService.java`; commit `8d11144`.

### D-18 Commits pequeños en Conventional Commits en español
- **Tema:** proceso
- **Contexto:** "la historia de commits se revisa" (§11) y el commit de la causa raíz debe poder citarse.
- **Alternativas consideradas:** (1) Un commit por corrección o grupo coherente, en Conventional Commits en español: pro, historia legible; contra, más disciplina. (2) Un solo commit grande al final: pro, rápido; contra, no se puede revisar ni revertir una corrección.
- **Decisión:** commits pequeños (por ejemplo `fix(calculo): ...`, `feat(seguridad): ...`), con la causa raíz del incidente en un commit propio.
- **Por qué:** §11 y §5.3 ("con su commit").
- **Consecuencias y trade-offs:** historia revisable. Costo: más tiempo en mensajes.
- **Dónde se ve:** `git log --oneline` (`1b182a4`, `aa0ccae`, `8bbbf8c`, `1571f01`, `8085280`, `8d11144`, `f96eb20`, `68cf8d2`).

### D-19 Qué errores de PagosRed dejan FALLIDA y cuáles EN_PROCESO
- **Tema:** diseño
- **Contexto:** el código marcaba FALLIDA ante cualquier error; el log 40 muestra 6 cancelaciones FALLIDA con la transferencia EN_PROCESO en PagosRed.
- **Alternativas consideradas:** (1) 400 y 401 → FALLIDA (reintentable con la misma referencia, consultando antes `GET ?referencia`); 504, 503, 429 y timeout → EN_PROCESO: pro, no declara fallida una transferencia que puede existir; contra, más estados posibles. (2) Todo error → FALLIDA (código original): pro, simple; contra, es el defecto del log 40.
- **Decisión:** la opción 1.
- **Por qué:** un 504 no significa que la transferencia no se creó (§4.2); 400 y 401 sí son rechazos definitivos de la petición.
- **Consecuencias y trade-offs:** menos falsos fallos. Una FALLIDA siempre se reconcilia antes de reintentar.
- **Dónde se ve:** `infrastructure/adapter/out/pagosred/PagosRedClient.java`, `application/service/DevolucionService.java`; commits `8085280` y `8d11144`.

### D-20 X-Request-Id solo para rastrear
- **Tema:** patrón
- **Contexto:** los portales envían `X-Request-Id`, igual en el reenvío. Se puede usar para correlacionar o como llave de idempotencia.
- **Alternativas consideradas:** (1) Solo para trazar (MDC en los logs) y basar la idempotencia en la cancelación: pro, una cancelación tiene como máximo una transferencia sin importar quién la pida; contra, no detecta por sí solo que un reenvío es el mismo. (2) Usarlo como llave de idempotencia: pro, es la señal del portal; contra, una operación distinta sobre la misma cancelación tendría otra llave y podría pagar dos veces.
- **Decisión:** se lee, se valida con `[A-Za-z0-9-]{1,64}` (evita inyectar saltos de línea en los logs) y va al MDC; no es llave.
- **Por qué:** §6: "una cancelación genera como máximo una transferencia".
- **Consecuencias y trade-offs:** logs correlacionables y idempotencia independiente del portal.
- **Dónde se ve:** `infrastructure/adapter/in/web/CancelacionController.java`, `application.yml` (patrón del log); commit `1571f01`.

### D-21 Token OAuth en caché
- **Tema:** rendimiento
- **Contexto:** el código pedía un token en cada intento; el límite es 10 por minuto y el log 36 muestra un 429.
- **Alternativas consideradas:** (1) Guardar el token hasta 60 s antes de que venza (dura 30 min): pro, una solicitud de token atiende miles de pagos; contra, hay que proteger la caché frente a hilos. (2) Un token por intento (original): pro, ninguno; contra, el 429 del log 36.
- **Decisión:** caché en memoria con `synchronized` en `obtenerToken`. Un 429 al pedir el token deja la cancelación EN_PROCESO, sin reintentar.
- **Por qué:** el límite de 10 por minuto y los picos de nómina.
- **Consecuencias y trade-offs:** con 2 réplicas hay 2 cachés (2 tokens): sigue lejos del límite. Si el token se revoca, falla hasta que vence la caché.
- **Dónde se ve:** `infrastructure/adapter/out/pagosred/PagosRedClient.java`, `PagosRedContratoTest`; commit `8085280`.

### D-22 Reenvío de una cancelación EN_PROCESO sin transferencia en PagosRed
- **Tema:** patrón
- **Contexto:** si una cancelación queda EN_PROCESO y PagosRed nunca la registró (por ejemplo, un 429 al pedir el token), quedaría atascada.
- **Alternativas consideradas:** (1) En el reenvío, consultar `GET ?referencia`; si la lista está vacía, enviar POST con la **misma** referencia guardada. Si PagosRed ya la tenía, responde 409 con la existente y se marca PAGADA: pro, no se atasca y sigue habiendo como máximo una transferencia; contra, depende de que PagosRed cumpla el 409. (2) Dejarla atascada hasta una conciliación manual: pro, ninguna llamada extra; contra, el cliente espera sin pago.
- **Decisión:** opción 1. Si el `GET` falla, se responde el estado actual sin enviar nada.
- **Por qué:** la referencia fija es la llave de idempotencia del lado de PagosRed.
- **Consecuencias y trade-offs:** cierra el bloqueo detectado en la revisión. Si PagosRed no aplicara el 409, podría haber duplicados.
- **Dónde se ve:** `application/service/DevolucionService.java`, `DevolucionServiceTest`, `PagosRedContratoTest`; commit `8d11144`.

### D-23 El reenvío usa el beneficiario y la cuenta de la solicitud actual
- **Tema:** diseño
- **Contexto:** al reintentar un pago hay que elegir qué datos de beneficiario y cuenta se envían: los guardados o los de la nueva solicitud.
- **Alternativas consideradas:** (1) Los de la solicitud actual: pro, permite corregir una cuenta mal escrita en un pago FALLIDA; contra, un reenvío podría cambiar la cuenta si PagosRed aún no tiene la transferencia. (2) Los guardados: pro, la cuenta no cambia; contra, no se puede corregir un dato rechazado y hay que descifrar datos guardados.
- **Decisión:** la solicitud actual. El beneficiario siempre se valida contra el tomador. Si PagosRed ya tiene la transferencia, el 409 devuelve la original, así que la nueva cuenta no se usa.
- **Por qué:** es la lectura más simple y el control (tomador + una transferencia máxima) acota el riesgo.
- **Consecuencias y trade-offs:** queda como hallazgo medio y como riesgo: un reenvío con otra cuenta puede cambiar el destino mientras no exista la transferencia.
- **Dónde se ve:** `application/service/DevolucionService.java`; commit `8d11144`.

### D-24 Entorno local con un carácter no ASCII en la ruta
- **Tema:** proceso
- **Contexto:** la ruta del proyecto en esta máquina contiene una "é". El proceso que ejecuta las pruebas de Gradle (`GradleWorkerMain`) falla en Windows con esa ruta.
- **Alternativas consideradas:** (1) Usar uniones de carpeta (junction) en una ruta ASCII fuera del repositorio, y documentar la limitación: pro, no cambia el código ni la ubicación de la entrega; contra, hay que explicar la nota de entorno. (2) Mover el proyecto: pro, soluciona de raíz; contra, el espacio de trabajo del reto está fijado. (3) Cambiar la configuración de Gradle dentro del repositorio: pro, ninguno; contra, ensuciaría la entrega con ajustes que solo sirven en esta máquina.
- **Decisión:** la solución temporal queda fuera del repositorio. El `README.md` avisa que con rutas no ASCII hay que clonar en una ruta ASCII. El comando oficial sigue siendo `./gradlew test`.
- **Por qué:** el problema es del entorno, no del servicio.
- **Consecuencias y trade-offs:** quien clone en una ruta ASCII no tiene el problema.
- **Dónde se ve:** `README.md` (Requisitos previos).

### D-25 El secreto ya publicado se rota, no se oculta
- **Tema:** seguridad
- **Contexto:** el `client-secret` estaba en `application.yml` en el commit recibido (`15ea8ff`).
- **Alternativas consideradas:** (1) Sacarlo del código, avisar que hay que rotarlo en PagosRed y no reescribir la historia: pro, es lo que de verdad corta el riesgo; contra, la acción depende de otra persona. (2) Reescribir la historia con `filter-repo` o `--force`: pro, el valor desaparece del repositorio; contra, el valor ya se copió, el historial publicado cambia para todos.
- **Decisión:** corrección en el código (D-15) y rotación pendiente como riesgo.
- **Por qué:** un secreto que se vio ya no es secreto; la historia no lo recupera.
- **Consecuencias y trade-offs:** la rotación no la hace el servicio: queda registrada para el dueño del secreto.
- **Dónde se ve:** `REVISION.md` (Parte 2); `RIESGOS.md`.

### D-26 Errata en un mensaje de commit: no se reescribe la historia
- **Tema:** proceso
- **Contexto:** el mensaje del commit `1571f01` tiene una errata ("enmascararos"); además las líneas `Refs` y de atribución no son uniformes entre commits. El commit `15ea8ff` (código recibido) no trae línea de coautoría.
- **Alternativas consideradas:** (1) Dejarlos tal cual y anotarlo: pro, la historia ya se envió a `origin` y no se toca; contra, queda la errata. (2) Reescribir con `rebase` y `push --force`: pro, mensajes limpios; contra, cambia hashes ya publicados y citados en este documento.
- **Decisión:** no se reescribe la historia publicada. Se deja anotado aquí.
- **Por qué:** los hashes de este documento deben seguir siendo válidos y el reto exige no usar `--force`.
- **Consecuencias y trade-offs:** una errata visible a cambio de una historia estable.
- **Dónde se ve:** `git log` (`1571f01`).

### D-27 Arquitectura hexagonal sobre Spring MVC y JPA
- **Tema:** arquitectura
- **Contexto:** a las 21:24, ya cerradas las tres partes, el usuario pidió organizar el servicio con arquitectura hexagonal.
- **Alternativas consideradas:** (1) Dejar las capas tal como venían (`config, dominio, repositorio, servicio, integracion, web, simulador`): pro, no se mueve ningún archivo; contra, los servicios dependen de clases concretas de Spring Data y de HTTP. (2) Puertos mínimos, solo para PagosRed y los repositorios: pro, menos archivos; contra, el controlador seguiría conociendo los servicios. (3) Hexagonal completa con reactivo: pro, es el estándar de referencia; contra, mezcla dos cambios grandes a la vez (ver D-30). (4) Hexagonal completa sobre MVC y JPA (elegida).
- **Decisión:** tres capas. `domain` (`model`, `service`, `exception`), `application` (`port/in` con los casos de uso, `port/out` con los puertos de salida, `service` con su implementación) e `infrastructure` (`adapter/in/web`, `adapter/out/persistence`, `adapter/out/pagosred`, `config`, `simulador`). Decidida por el usuario.
- **Por qué:** el servicio queda separado por responsabilidades y las reglas de negocio se prueban sin Spring ni base de datos (las pruebas de servicio usan mocks de los puertos de salida).
- **Consecuencias y trade-offs:** se mueven todos los archivos y esto se aleja del "no reescribir el servicio" del enunciado (§1). Se acepta porque el comportamiento no cambia (mismos endpoints, JSON, códigos y reglas) y las 68 pruebas existentes sirven de red; se repitieron además la regresión HTTP y la medición de rendimiento. Desviaciones aceptadas: los repositorios de Spring Data implementan directamente los puertos de salida (no hay clases adaptadoras aparte); el límite de consultas concurrentes (D-12) pasó del controlador a `ConsultaCancelacionesService`, porque los controladores no pueden usar `application.service`; por lo mismo `ConsultaSaturadaException` quedó en `application.port.in`.
- **Dónde se ve:** el árbol de paquetes en `README.md`; commit `3fb7bd0`.

### D-28 Las entidades del dominio conservan jakarta.persistence
- **Tema:** arquitectura
- **Contexto:** hay que decidir si el dominio es puro o si puede tener las anotaciones de JPA.
- **Alternativas consideradas:** (1) Un modelo JPA separado en infraestructura con mappers hacia el dominio: pro, dominio sin dependencias de persistencia; contra, el doble de clases y más riesgo de errores en poco tiempo. (2) Entidades con anotaciones `jakarta.persistence` en el dominio y los servicios con `@Service`, `@Transactional` y `TransactionTemplate` de Spring (elegida).
- **Decisión:** la opción 2, por pragmatismo y por tiempo. Para que el dominio no importe nada de `infrastructure`, la conversión de cifrado de `beneficiarioDocumento` y `cuentaNumero` se declara en `META-INF/orm.xml` y no con `@Convert` en la entidad.
- **Por qué:** es lo que cabía en el tiempo sin cambiar el comportamiento.
- **Consecuencias y trade-offs:** el dominio depende de la API de persistencia (`jakarta.persistence`), no de Spring. Si se cambiara de tecnología de acceso a datos habría que tocar las entidades.
- **Dónde se ve:** `domain/model/Cancelacion.java`, `src/main/resources/META-INF/orm.xml`, `CifradoDatosConverterTest`; commit `3fb7bd0`.

### D-29 ArchUnit como dependencia nueva de prueba
- **Tema:** dependencias
- **Contexto:** las reglas de dependencia entre capas deben cumplirse siempre, no solo cuando alguien las recuerda.
- **Alternativas consideradas:** (1) Revisión manual: pro, sin dependencia; contra, se olvida y no falla el build. (2) Módulos Gradle separados por capa: pro, el compilador impide la dependencia; contra, reorganiza el build y se aleja más del código base. (3) ArchUnit (elegida): pro, una prueba que corre con `./gradlew test`; contra, una dependencia más.
- **Decisión:** `com.tngtech.archunit:archunit-junit5:1.3.0` solo para pruebas. No está en el BOM de Spring Boot, por eso lleva versión explícita. La prueba `ArquitecturaHexagonalTest` tiene 4 reglas.
- **Por qué:** la dependencia es solo de prueba y no afecta el código que se ejecuta.
- **Consecuencias y trade-offs:** una dependencia de prueba más que mantener. La prueba excluye las clases de prueba con una opción propia (`SinClasesDePrueba`) además de `DoNotIncludeTests`.
- **Dónde se ve:** `build.gradle`, `src/test/java/co/cordillera/cancelaciones/architecture/ArquitecturaHexagonalTest.java`; commit `364101b`.

### D-30 Migración a WebFlux + R2DBC + WebClient
- **Estado:** Hecho.
- **Tema:** arquitectura
- **Contexto:** el usuario pidió llevar el servicio a programación reactiva.
- **Alternativas consideradas:** (1) Hacerlo en una rama aparte: pro, `main` queda estable; contra, más lento de integrar. (2) Solo documentarlo: pro, sin riesgo; contra, no cambia nada. (3) Migrar en `main` ahora: pro, es lo que pidió el usuario; contra, riesgo de no terminar y de tener que revertir. (4) WebFlux con JPA: descartada, porque JPA bloquea el hilo del event loop.
- **Decisión:** el usuario eligió la opción 3 (WebFlux, R2DBC y WebClient sobre la estructura hexagonal de D-27).
- **Resultado:** el servicio quedó en WebFlux, R2DBC (H2) y WebClient, sin `.block()`, sobre la misma estructura hexagonal. Dependencias nuevas: `spring-boot-starter-webflux`, `spring-boot-starter-data-r2dbc`, `r2dbc-h2` y `reactor-test` (pruebas). Los puertos devuelven `Mono` y `Flux`; el `UPDATE` condicional devuelve `Mono<Integer>`. Hay 75 pruebas en verde (StepVerifier y WebTestClient) y 5 reglas de ArchUnit que prohíben servlet, MVC, `jakarta.persistence`, `java.sql` y `RestTemplate` en `src/main`.
- **Trade-off:** hoy el servicio **no cumple** el p95 de 600 ms del enunciado (§6). Medición reactiva: p95 de 1.289 a 1.587 ms con 200.000 filas, y p95 de 2.242 ms con 28 respuestas 503 en la última corrida. La versión MVC (commit `364101b`) daba 530 ms con 2 millones de filas. El usuario detuvo el ajuste de rendimiento.
- **Hipótesis (sin comprobar):** el driver `r2dbc-h2`, el mapeo y la serialización de 15.000 filas por respuesta, y el límite de 5 consultas simultáneas. Siguiente paso: perfilar y medir con el driver R2DBC de PostgreSQL.
- **Pendiente conocido:** el `X-Request-Id` no aparece en los logs (baja abierta). `Cancelacion` conserva en memoria la referencia a `Vehiculo` y `Poliza` (aceptado).

## Qué probé, qué no y por qué

Todas las pruebas se ejecutan con un solo comando: `./gradlew test` (Windows: `.\gradlew.bat test`). Las pruebas siguen el patrón AAA y se nombran `debe..._cuando...`.

**Lo que probé**

| Parte | Pruebas | Qué cubren |
|---|---|---|
| Parte 1 | 31 | `CalculadoraDevolucionTest` (9), `CancelacionServiceTest` (12) y `CancelacionControllerTest` (10): los casos C-26-0001 a C-26-0008, límites de fechas, una sola cancelación por vigencia, 400 y 422 |
| Partes 1 y 2 | 60 en total | Se suman `PagosRedContratoTest` (10), `DevolucionServiceTest` (12), `DevolucionFlujoTest` (3) y `CifradoDatosConverterTest` (4) |
| Parte 3 | 68 en total con `./gradlew test` (8 nuevas) y 1 de rendimiento | Se suman `ConsultaCancelacionesServiceTest` (4), `LimiteConsultasConcurrentesTest` (3) y `PolizaControllerTest` (1, el 503). La de rendimiento (`./gradlew rendimiento`) mide el p95 con 2.000.001 filas y 25 concurrentes: 424 ms frente a un máximo de 600 ms |
| Migración reactiva (D-30) | 75 en total con `./gradlew test` | Pruebas con StepVerifier y WebTestClient y 5 reglas de ArchUnit. Rendimiento: **no cumple**, p95 de 1.289 a 1.587 ms con 200.000 filas y de 2.242 ms con 28 respuestas 503 en la última corrida (la versión MVC daba 530 ms con 2 millones) |
| Reorganización hexagonal (D-27) | 72 en total con `./gradlew test` | Las 68 anteriores, movidas o ajustadas sin cambiar lo que verifican, más 4 reglas de `ArquitecturaHexagonalTest` (ArchUnit). Se repitió `./gradlew rendimiento`: p95 de 530 ms frente a un máximo de 600 ms. Regresión HTTP a mano contra la aplicación levantada |

- Contrato de PagosRed contra el simulador: 201, 409 con la transferencia existente, 504 que queda registrada, timeout de lectura, lista vacía, un solo token para varias transferencias, 429 de token, 401 y referencia mayor a 20.
- Idempotencia: pago repetido, reenvío con la misma referencia, `EN_PROCESO` con y sin transferencia en PagosRed, GET que falla, FALLIDA que se reconcilia, y una prueba de flujo completo con una sola transferencia.
- Seguridad: la fila en H2 no contiene documento ni cuenta en claro y las respuestas y logs salen enmascarados.
- A mano contra la aplicación levantada (verificación aparte): 20 solicitudes simultáneas de cancelación sobre el mismo vehículo dieron 1 × 201 y 19 × 422, y 20 pagos simultáneos dieron una sola transferencia.

**Lo que no probé y por qué**

- **La latencia real de PagosRed.** El simulador no reproduce su comportamiento bajo carga; se simula con una referencia `TLEN` (3 s) y la prueba de contrato afirma que el servicio responde en menos de 2 s con INCIERTA. No hay acceso a PagosRed.
- **PostgreSQL 16 real.** Las pruebas corren con H2 en modo PostgreSQL. No se probaron los planes de ejecución, el pool contra `max_connections=100` ni la restricción única en el motor real. Habría que usar Testcontainers.
- **El timeout por HTTP contra la aplicación levantada.** El modo lento del simulador no se puede disparar por la API porque la referencia es `DEV` + id; se cubrió con `PagosRedContratoTest`.
- **Cobertura.** No es un criterio del enunciado; no se midió como puerta.
- **Ejecución en dos réplicas.** La reserva atómica depende de la base de datos, no de la memoria del proceso, pero no se levantaron dos instancias.
- **El rendimiento en producción.** La medición usa H2 en memoria, una sola réplica y el cliente en la misma máquina; no hay disco, red, planes de PostgreSQL ni la carga de los otros dos servicios y de las devoluciones. Los datos son sintéticos y uniformes. Son 200 muestras: el p95 es fiable en orden de magnitud, no al milisegundo. Tampoco se midió el código base con 2 millones de filas: se sabe por los logs que agota la memoria.
- **El POST de devolución bajo carga**, por la misma razón (sin PagosRed real) y porque el enunciado fija el presupuesto de 600 ms para la consulta.

## Lo que dejé fuera y por qué

- **Implementar `POST /cancelaciones/{id}/reversion`:** el enunciado (§5.3) pide solo la guía. Está en `GUIA-EXTENSION.md`.
- **Interfaz gráfica, nube, autenticación real, endpoints o entidades nuevas:** el enunciado dice que no se espera (§1).
- **Reescribir el servicio desde cero:** lo prohíbe el enunciado (§1). Migrar a WebFlux y R2DBC se pidió después y se hizo (D-30). Las filas de la tabla de pruebas anteriores a esa migración describen las versiones MVC y JPA, que quedan en la historia.
- **Un proceso programado que reconcilie las cancelaciones `EN_PROCESO`:** el enunciado no lo pide; hoy la reconciliación ocurre cuando se vuelve a llamar al POST de devolución. Queda como riesgo y como mejora.
- **Paginación del GET:** cambiaría el contrato de la sección 4.2.
- **Cargar C-26-0002 a C-26-0008 en `data.sql`:** el enunciado dice que `data.sql` solo trae C-26-0001; esos casos se cubren con pruebas.

## Si tuviera más tiempo

- Ajustar el p95 reactivo: perfilar, medir con el driver R2DBC de PostgreSQL y revisar el mapeo y la serialización de las 15.000 filas.
- Hacer que el `X-Request-Id` llegue a los logs con el contexto de Reactor.
- Rotar el secreto de PagosRed y gestionar la clave de cifrado en un gestor de secretos, con rotación.
- Un proceso programado que reconcilie las cancelaciones `EN_PROCESO` y `FALLIDA` con PagosRed y alerte si pasan de un tiempo.
- Probar contra PostgreSQL 16 real con Testcontainers: planes de consulta, el pool y la restricción única.
- Cifrar también `poliza.tomador_documento`.
- Una prueba de contrato contra el sandbox de PagosRed, no solo contra el simulador.
- Métricas (tiempos de PagosRed, número de pagos `EN_PROCESO`, uso del pool) y alertas.
- Repetir la medición de rendimiento contra PostgreSQL 16 con 2 millones de filas, con las devoluciones corriendo a la vez, revisar `EXPLAIN ANALYZE` y agregar una alerta sobre los 503 y el p95 del GET.
- Proponer a los portales una versión paginada del GET de cancelaciones.
- Manejadores para 404, 405 y 415; validación de formato de los parámetros de ruta; subir Spring Boot a 3.5.x.
