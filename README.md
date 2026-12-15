# cancelaciones-autos

Servicio de cancelaciones de pólizas de autos de Cordillera Seguros. Calcula la devolución de la prima no devengada y la paga a través de PagosRed ACH, una sola vez por cancelación, protegiendo el documento y la cuenta del beneficiario.

Tecnologías: Java 21, Spring Boot 3.3.5, Spring WebFlux, Project Reactor, Spring Data R2DBC con H2 en memoria, WebClient (cliente de PagosRed), Gradle 8.10.2 (wrapper incluido), JUnit 5, Mockito, AssertJ, StepVerifier (`reactor-test`), WebTestClient y ArchUnit 1.3.0 (reglas de arquitectura).

## Requisitos previos

- JDK 21 instalado y `JAVA_HOME` apuntando a él. Gradle se descarga solo con el wrapper (`gradlew`).
- Para clonar y probar en Windows, la ruta del proyecto debe tener solo caracteres ASCII. Si la ruta tiene letras como "é" o "ñ", el proceso que ejecuta las pruebas de Gradle falla en Windows. Solución: clonar el proyecto en una ruta sin esos caracteres, por ejemplo `C:\proyectos\cancelaciones`.

## Variables de entorno

| Variable | Para qué sirve | Obligatoria |
|---|---|---|
| `PAGOSRED_CLIENT_SECRET` | Secreto del cliente OAuth de PagosRed. No está en el repositorio. | Sí, contra PagosRed real. El simulador local no la valida. |
| `CANCELACIONES_CLAVE_CIFRADO` | Clave AES de 128, 192 o 256 bits en Base64 para cifrar el documento y la cuenta del beneficiario en la base de datos. | Sí, en todo entorno que no sea el perfil `local`. Sin ella el servicio no arranca. |

El perfil `local` (lo activa `bootRun` y también las pruebas) trae una clave de cifrado de prueba en `src/main/resources/application-local.yml`. Es pública y **no es productiva**: nunca se usa fuera de local.

## Probar (un solo comando)

Ejecuta todas las pruebas unitarias, de contrato de PagosRed, de flujo y de arquitectura (ArchUnit):

```bash
./gradlew test
```

```powershell
.\gradlew.bat test
```

Los resultados quedan en `build/reports/tests/test/index.html`.

### Medir el rendimiento

> **Advertencia:** con la versión reactiva (WebFlux y R2DBC) el servicio **no cumple** hoy el p95 de 600 ms. Se midieron p95 de 1.289 a 1.587 ms con 200.000 filas, y de 2.242 ms con 28 respuestas 503 en la última corrida. La versión MVC daba 530 ms con 2 millones de filas. El ajuste quedó pendiente: ver `RIESGOS.md`.

Mide el endpoint más exigido, `GET /polizas/{numero}/cancelaciones`, con 2 millones de filas y 25 consultas concurrentes, y comprueba que el p95 sea menor que 600 ms. No forma parte de `test` porque es pesada.

```bash
./gradlew rendimiento
```

```powershell
.\gradlew.bat rendimiento
```

Tarda cerca de 1 minuto (unos 40 s en cargar los datos). Levanta la aplicación completa, carga una flota de 4.500 vehículos con 15.000 cancelaciones más relleno hasta 2.000.001 filas en H2, hace 3 rondas de calentamiento y 8 rondas de 25 peticiones concurrentes, y escribe en la salida la línea `RENDIMIENTO resultado: ... p95=... ms`. Necesita unos 3 GB de memoria libre. Opcional: `-Drendimiento.filas=500000` baja el volumen. Resultado obtenido y límites: ver `RIESGOS.md`.

## Ejecutar

```bash
./gradlew bootRun
```

```powershell
.\gradlew.bat bootRun
```

`bootRun` activa el perfil `local`: el servicio queda en `http://localhost:8080`, con H2 en memoria y el simulador de PagosRed. Para detenerlo, `Ctrl+C`.

La base de datos se crea en cada arranque con `src/main/resources/schema.sql` y se carga con `src/main/resources/data.sql` (pólizas, vehículos y la cancelación C-26-0001).

## Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/cancelaciones` | Registra la cancelación de un vehículo y calcula la devolución |
| POST | `/cancelaciones/{id}/devolucion` | Paga la devolución al tomador de la póliza por PagosRed |
| GET | `/polizas/{numero}/cancelaciones?desde=&hasta=` | Cancelaciones de los vehículos de una póliza |
| GET | `/actuator/health` | Estado del servicio |

Los errores se devuelven como `{"error": "mensaje"}`: 400 si el cuerpo o los parámetros son inválidos, 404 si no existe la cancelación, 422 si la regla de negocio no lo permite, 503 con `Retry-After: 1` si ya hay 5 consultas de póliza en curso en la réplica (solo el GET de cancelaciones), y 500 con el mensaje fijo `Error interno`.

### POST /cancelaciones

Cuerpo: `placa`, `motivo` (`SOLICITUD_TOMADOR` o `REVOCACION_ASEGURADORA`) y `fecha_efectiva` (opcional, formato `AAAA-MM-DD`; solo cuenta para la solicitud del tomador). Responde 201 con `id`, `fecha_efectiva`, `valor_devolucion` y `estado` (`CALCULADA`, o `CERRADA` si la devolución es 0).

```bash
curl -X POST http://localhost:8080/cancelaciones \
  -H "Content-Type: application/json" \
  -d '{"placa":"TXB611","motivo":"REVOCACION_ASEGURADORA"}'
```

```powershell
curl.exe -X POST http://localhost:8080/cancelaciones -H "Content-Type: application/json" -d '{\"placa\":\"TXB611\",\"motivo\":\"REVOCACION_ASEGURADORA\"}'
```

### POST /cancelaciones/{id}/devolucion

Cuerpo: `beneficiario` (`tipo_documento`, `numero_documento`, `nombre`) y `cuenta` (`banco`, `tipo`, `numero`). El beneficiario debe ser el tomador de la póliza (mismo tipo y número de documento). Cabecera opcional `X-Request-Id` (letras, números y guiones, hasta 64) para rastrear el envío y el reenvío en los logs.

Respuestas: 200 con el estado del pago (`PAGADA`, `EN_PROCESO` si PagosRed no confirmó a tiempo, o `FALLIDA`), la `referencia_pago` y el `id_transferencia`. El documento y la cuenta salen enmascarados (`****2773`). 422 si el beneficiario no es el tomador o la cancelación está `CERRADA`; 404 si no existe; 400 si el cuerpo es inválido.

Es seguro repetir la llamada: una cancelación `PAGADA` devuelve la misma transferencia y nunca se crea una segunda.

```bash
curl -X POST http://localhost:8080/cancelaciones/C-26-0009/devolucion \
  -H "Content-Type: application/json" -H "X-Request-Id: req-1" \
  -d '{"beneficiario":{"tipo_documento":"NIT","numero_documento":"890912773","nombre":"Distribuidora Antioqueña de Alimentos S.A."},"cuenta":{"banco":"Banco de Bogota","tipo":"corriente","numero":"00012345678"}}'
```

```powershell
curl.exe -X POST http://localhost:8080/cancelaciones/C-26-0009/devolucion -H "Content-Type: application/json" -H "X-Request-Id: req-1" -d '{\"beneficiario\":{\"tipo_documento\":\"NIT\",\"numero_documento\":\"890912773\",\"nombre\":\"Distribuidora Antioquena de Alimentos S.A.\"},\"cuenta\":{\"banco\":\"Banco de Bogota\",\"tipo\":\"corriente\",\"numero\":\"00012345678\"}}'
```

(El ejemplo usa el id `C-26-0009`, que es el primero que se crea en una base recién arrancada con el ejemplo anterior.)

### GET /polizas/{numero}/cancelaciones

Parámetros opcionales `desde` y `hasta` (`AAAA-MM-DD`), que filtran por fecha de solicitud (ambos incluidos). Devuelve la placa, el motivo, las fechas, el valor de la devolución y el estado de cada cancelación.

```bash
curl "http://localhost:8080/polizas/AU-310045/cancelaciones"
```

```powershell
curl.exe "http://localhost:8080/polizas/AU-310045/cancelaciones"
```

## PagosRed y el simulador

En local, el servicio llama al simulador incluido en `/simulador/pagosred` (paquete `infrastructure.simulador`). Solo existe con el perfil `local`: en otros entornos no se carga. En producción, `pagosred.base-url` debe apuntar a PagosRed ACH.

El simulador reproduce el contrato: token OAuth con límite de 10 por minuto (429 con `Retry-After`), 201 con estado `EN_PROCESO`, 409 con la transferencia existente si la referencia se repite, 400, 401 sin token y consulta por referencia. Para pruebas, una referencia que empieza por `T504` registra la transferencia y responde 504, y una que empieza por `TLEN` la registra y tarda 3 segundos.

Configuración del cliente (`application.yml`): `pagosred.timeout-conexion` (0,5 s) y `pagosred.timeout-lectura` (1,5 s).

## Estructura

El código sigue la arquitectura hexagonal sobre Spring WebFlux y R2DBC. Las dependencias van de afuera hacia adentro: `infrastructure` conoce a `application`, `application` conoce a `domain` y `domain` no conoce a nadie.

```
src/main/java/co/cordillera/cancelaciones
  domain/
    model/                         entidades (Cancelacion, Poliza, Vehiculo), estados, motivo y enmascarado de datos
    service/                       CalculadoraDevolucion: la regla de cálculo, Java puro
    exception/                     NoEncontradoException y ReglaNegocioException
  application/
    port/in/                       casos de uso (RegistrarCancelacionUseCase, PagarDevolucionUseCase, ConsultarCancelacionesUseCase), comandos y la vista de consulta
    port/out/                      puertos de salida: repositorios (CancelacionRepositoryPort, VehiculoRepositoryPort) y la pasarela de pagos (PasarelaPagosPort)
    service/                       implementan los casos de uso: CancelacionService, DevolucionService, ConsultaCancelacionesService, LimiteConsultasConcurrentes
  infrastructure/
    adapter/in/web/                controladores REST, ManejadorErrores y dto/
    adapter/out/persistence/       adaptadores R2DBC (implementan los puertos) y CifradoDatosConverter
    adapter/out/pagosred/          PagosRedClient: cliente HTTP de PagosRed (implementa PasarelaPagosPort)
    config/                        reloj del sistema y bean de la calculadora
    simulador/                     simulador local de PagosRed
```

ArchUnit hace cumplir las reglas de dependencia en `gradlew test` (prueba `ArquitecturaHexagonalTest`): el dominio no depende de Spring, de `application` ni de `infrastructure`; `application` no depende de `infrastructure`, de Spring Web ni de Spring Data; los controladores solo usan los casos de uso (`port.in`). Si una regla se rompe, la prueba falla.

Más documentos: `REVISION.md` (hallazgos y correcciones), `DECISIONES.md` (decisiones y supuestos), `GUIA-EXTENSION.md` (cómo agregar la reversión de una cancelación), `INCIDENTE.md` (el incidente del 30 de noviembre: línea de tiempo, causa raíz y corrección) y `RIESGOS.md` (riesgos de volver a producción y medición de rendimiento).
