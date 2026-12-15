# Guía: cómo agregar `POST /cancelaciones/{id}/reversion`

Esta guía es para un desarrollador junior. Explica paso a paso cómo agregar un endpoint que **anula una cancelación que todavía no se ha pagado**. El endpoint **no está implementado**: aquí solo se explica cómo hacerlo.

Antes de empezar, corre `./gradlew test` (Windows: `.\gradlew.bat test`). Si todo pasa, parte de una base sana.

## 1. Qué significa "anular" y qué reglas tiene

Una cancelación tiene un estado (`dominio/EstadoCancelacion.java`). Los estados que existen hoy son:

| Estado | Qué significa |
|---|---|
| `CALCULADA` | La devolución está calculada y falta pagarla |
| `CERRADA` | La devolución es 0: no hay nada que pagar |
| `EN_PROCESO` | Ya se envió el pago a PagosRed y no hay confirmación todavía |
| `PAGADA` | PagosRed confirmó la transferencia |
| `FALLIDA` | PagosRed rechazó el pago (error 400 o 401) |

Reglas de la reversión:

| Estado actual | Resultado |
|---|---|
| `CALCULADA` o `CERRADA` | Se puede revertir: 200 |
| `FALLIDA` | Solo si antes se consultó `GET /v1/transferencias?referencia=` en PagosRed y la lista vino vacía (PagosRed no tiene la transferencia). Si tiene una, no se puede revertir. Para una primera versión es válido dejar `FALLIDA` fuera y responder 422. |
| `EN_PROCESO` | **Nunca**: puede que PagosRed ya tenga la transferencia. 422 |
| `PAGADA` | **Nunca**: ya se pagó. 422 |
| Estado `REVERTIDA` (ya revertida) | 422 (no se revierte dos veces) |
| La cancelación no existe | 404 |

Por qué `EN_PROCESO` está prohibido: un 504 de PagosRed no significa que la transferencia no se creó. Si se revierte y luego PagosRed termina de registrarla, se pagaría una cancelación anulada.

## 2. Recorrido por las capas

La petición pasa por estas capas, todas en `src/main/java/co/cordillera/cancelaciones`:

```
CancelacionController  ->  ReversionService (nuevo)  ->  CancelacionRepository  ->  base de datos
        web/                   servicio/                      repositorio/
```

Y los errores los convierte `web/ManejadorErrores.java` en respuestas HTTP.

### Paso 1. Agregar el estado nuevo (dominio)

Archivo: `dominio/EstadoCancelacion.java`. Agrega el valor `REVERTIDA`:

```java
public enum EstadoCancelacion {
    CALCULADA, CERRADA, EN_PROCESO, PAGADA, FALLIDA, REVERTIDA
}
```

Es un valor del enum, no una entidad nueva. La columna `estado` es `VARCHAR(12)`: `REVERTIDA` tiene 9 caracteres, cabe.

Revisa los lugares que usan los estados para decidir qué pasa con `REVERTIDA`:

- `servicio/DevolucionService.java`: `RESERVABLES` solo tiene CALCULADA y FALLIDA, así que una cancelación revertida **no se puede pagar** (el `UPDATE` no afecta ninguna fila). Aun así, agrega una prueba que lo confirme (paso 7).
- Busca otros usos con `grep -rn "EstadoCancelacion" src/main`.

Agrega un método en `dominio/Cancelacion.java`, igual que los otros cambios de estado (`marcarPagada`, `marcarFallida`), solo si lo necesitas para tener el objeto actualizado en memoria.

### Paso 2. Hacer el cambio atómico (repositorio)

Archivo: `repositorio/CancelacionRepository.java`.

El problema: mientras alguien revierte, otro puede estar pagando. Si el servicio hace "leer el estado, ver que es CALCULADA, y luego guardar REVERTIDA", entre las dos acciones el pago puede haber empezado. Resultado: una cancelación revertida y pagada a la vez.

La solución es la misma que usa `reservarPago` para pagar: **un `UPDATE` con condición**. La base de datos lo ejecuta como una sola operación y dice cuántas filas cambió:

```java
@Modifying(flushAutomatically = true, clearAutomatically = true)
@Query("update Cancelacion c set c.estado = :nuevo "
        + "where c.id = :id and c.estado in :revertibles")
int revertir(@Param("id") String id,
             @Param("nuevo") EstadoCancelacion nuevo,
             @Param("revertibles") Collection<EstadoCancelacion> revertibles);
```

Cómo se interpreta el resultado:

- Devuelve `1`: este `UPDATE` ganó, la cancelación quedó `REVERTIDA`.
- Devuelve `0`: no se cambió nada. O el estado ya no era revertible (alguien pagó o reservó el pago antes), o ya estaba revertida. Se lee la cancelación de nuevo y se responde 422.

Como `reservarPago` (CALCULADA o FALLIDA a EN_PROCESO) y `revertir` (CALCULADA o CERRADA a REVERTIDA) actúan sobre la misma fila con condiciones sobre el estado, la base de datos deja pasar a **uno solo**. No hace falta bloquear nada ni usar `synchronized`.

### Paso 3. Crear el servicio (servicio)

Crea `servicio/ReversionService.java` con la forma del resto de servicios (`@Service`, dependencias por constructor):

1. Busca la cancelación con `cancelacionRepository.findById(id)`. Si no existe, lanza `NoEncontradoException("No existe la cancelación " + id)` (el manejador de errores la convierte en 404).
2. Ejecuta `revertir(id, REVERTIDA, EnumSet.of(CALCULADA, CERRADA))`.
3. Si devolvió `1`, vuelve a leer la cancelación y devuélvela.
4. Si devolvió `0`, lanza `ReglaNegocioException` con un mensaje claro según el estado que se lee (por ejemplo "La cancelación ya fue pagada o está en proceso de pago" o "La cancelación ya fue revertida"). Se convierte en 422.

Reglas de estilo del proyecto:

- No pongas `@Transactional` alrededor de llamadas HTTP. En este endpoint no hay llamada a PagosRed (salvo el caso opcional de `FALLIDA`), así que una transacción corta basta; usa el mismo `TransactionTemplate` que `DevolucionService` o un `@Transactional` solo en el método que toca la base.
- Los mensajes de error no deben incluir documentos, cuentas ni datos internos.

**Caso opcional `FALLIDA`.** Si decides soportarlo: primero llama a `pagosRedClient.buscarPorReferencia(referencia)` (con la referencia guardada en la cancelación). Si la lista no está vacía, responde 422. Si el `GET` falla (timeout, 5xx), responde 422 también: es mejor no revertir que revertir una cancelación que quizá se pagó. Si la lista está vacía, ejecuta el `UPDATE` con `FALLIDA` entre los estados revertibles. Esa llamada va **fuera** de la transacción, igual que en `DevolucionService`.

### Paso 4. Decidir qué pasa con la restricción única (datos)

En `schema.sql` la tabla `cancelacion` tiene `UNIQUE (placa, vigencia_desde)`: un vehículo se cancela una sola vez por vigencia. Una cancelación `REVERTIDA` sigue ocupando esa fila. Hay que decidir qué quiere el negocio:

| Opción | Qué hace | Ventaja | Costo |
|---|---|---|---|
| A. La revertida sigue contando (la más simple) | No se toca la base. El vehículo no se puede volver a cancelar en esa vigencia. | Cero cambios de esquema; no hay riesgo de dos cancelaciones activas | Si fue un error, no se puede crear otra cancelación para el vehículo hasta la siguiente vigencia |
| B. La revertida libera el vehículo | La restricción deja de contar las filas revertidas, y la consulta previa `existsByVehiculoPlacaAndFechaEfectivaBetween` también las ignora. | Permite cancelar de nuevo | Hay que cambiar el esquema y las dos reglas a la vez |

Para la opción B, en PostgreSQL 16 se usa un índice único parcial (`CREATE UNIQUE INDEX ... ON cancelacion (placa, vigencia_desde) WHERE estado <> 'REVERTIDA'`). H2 no lo soporta de la misma forma, así que habría que decidir cómo mantener el mismo comportamiento en las pruebas (por ejemplo, borrar la restricción y validar en el servicio, con el riesgo de carrera que eso tiene). Por eso la recomendación para una primera versión es la **opción A**; anota la decisión en `DECISIONES.md`.

En cualquier caso, la consulta `existsByVehiculoPlacaAndFechaEfectivaBetween` de `CancelacionService` sigue cumpliendo la regla "una sola vez por vigencia" con la opción A.

### Paso 5. Agregar el endpoint (web)

Archivo: `web/CancelacionController.java`. Inyecta `ReversionService` por el constructor y agrega:

```java
@PostMapping("/{id}/reversion")
public CancelacionRespuesta revertir(@PathVariable String id) {
    return CancelacionRespuesta.de(reversionService.revertir(id));
}
```

- No necesita cuerpo.
- La respuesta reutiliza `CancelacionRespuesta`, que ya enmascara el documento y la cuenta. **No crees otro DTO que devuelva datos sin enmascarar.**
- Si el portal manda `X-Request-Id`, puedes reutilizar el mismo manejo del MDC que tiene `pagar` para que el log quede rastreable.

Códigos HTTP:

| Código | Cuándo |
|---|---|
| 200 | La cancelación quedó `REVERTIDA` |
| 404 | La cancelación no existe |
| 422 | El estado no permite revertir (`EN_PROCESO`, `PAGADA`, `FALLIDA` sin confirmar, ya `REVERTIDA`) |
| 500 | Error no previsto, con el mensaje fijo `Error interno` |

### Paso 6. Errores (web)

`web/ManejadorErrores.java` ya convierte `NoEncontradoException` en 404 y `ReglaNegocioException` en 422, con el cuerpo `{"error": "..."}`. Si usas esas dos excepciones **no tienes que cambiar nada** en este archivo. Solo tendrías que tocarlo si inventas una excepción nueva.

### Paso 7. Pruebas (patrón AAA)

Todas las pruebas del proyecto siguen el patrón **Arrange - Act - Assert** (preparar, ejecutar, verificar) y se llaman `debe..._cuando...`.

**Pruebas del servicio** (`src/test/java/.../servicio/ReversionServiceTest.java`, con Mockito, igual que `DevolucionServiceTest`):

| Prueba | Preparar | Verificar |
|---|---|---|
| `debeRevertir_cuandoEstaCalculada` | repositorio devuelve 1 | estado `REVERTIDA` |
| `debeRevertir_cuandoEstaCerrada` | repositorio devuelve 1 | estado `REVERTIDA` |
| `debeResponder422_cuandoEstaPagada` | `UPDATE` devuelve 0 y la cancelación está `PAGADA` | `ReglaNegocioException` |
| `debeResponder422_cuandoEstaEnProceso` | `UPDATE` devuelve 0 y está `EN_PROCESO` | `ReglaNegocioException`; **nunca** se llama a PagosRed |
| `debeResponder422_cuandoYaEstaRevertida` | `UPDATE` devuelve 0 y está `REVERTIDA` | `ReglaNegocioException` |
| `debeResponder404_cuandoNoExiste` | `findById` vacío | `NoEncontradoException` |

Una prueba extra, del lado del pago: `debeResponder422_cuandoSePagaUnaCancelacionRevertida` en `DevolucionServiceTest` o en una prueba de flujo.

**Pruebas del controlador** (`src/test/java/.../web/`, con `MockMvc`, como `CancelacionControllerTest`):

1. Crea una cancelación con `POST /cancelaciones` y revierte con `POST /cancelaciones/{id}/reversion` y espera 200 con `"estado":"REVERTIDA"`.
2. Revierte una cancelación que no existe y espera 404.
3. Revierte dos veces la misma y espera 200 y luego 422.
4. Intenta pagar (`/devolucion`) una cancelación revertida y espera 422.

**Prueba de concurrencia (recomendada).** Lanza varios hilos que revierten la misma cancelación a la vez: exactamente uno debe recibir 200 y los demás 422. Si el pago y la reversión compiten, solo uno de los dos debe ganar: nunca una cancelación pagada y revertida a la vez.

Recuerda que los tests usan un `Clock` fijo (2026-11-27) y que `CancelacionControllerTest` usa `@DirtiesContext` para que la base de datos no se mezcle entre pruebas.

## 3. Lista de verificación final

- [ ] `EstadoCancelacion` tiene `REVERTIDA` y la columna `estado` la acepta.
- [ ] `CancelacionRepository.revertir` es un `UPDATE` condicional que devuelve el número de filas.
- [ ] Solo `CALCULADA` y `CERRADA` se revierten (y `FALLIDA` únicamente con la consulta a PagosRed vacía).
- [ ] `EN_PROCESO` y `PAGADA` responden 422; una cancelación que no existe responde 404.
- [ ] Una cancelación `REVERTIDA` no se puede pagar (422 o `UPDATE` de 0 filas) y no se llama a PagosRed.
- [ ] La respuesta usa `CancelacionRespuesta` (datos enmascarados) y los logs no tienen documentos ni cuentas.
- [ ] Decidiste qué pasa con `UNIQUE (placa, vigencia_desde)` y lo escribiste en `DECISIONES.md`.
- [ ] Hay pruebas de servicio, de controlador y de concurrencia, con el patrón AAA.
- [ ] `./gradlew test` pasa completo.
- [ ] Actualizaste la tabla de endpoints del `README.md`.
- [ ] El commit es pequeño y tiene un mensaje claro, por ejemplo `feat(reversion): anular cancelaciones no pagadas`.
