# Guía: cómo agregar `POST /cancelaciones/{id}/reversion`

Esta guía es para un desarrollador junior. Explica paso a paso cómo agregar un endpoint que **anula una cancelación que todavía no se ha pagado**. El endpoint **no está implementado**: aquí solo se explica cómo hacerlo.

Antes de empezar, corre `./gradlew test` (Windows: `.\gradlew.bat test`). Si todo pasa, parte de una base sana.

## 1. Qué significa "anular" y qué reglas tiene

Una cancelación tiene un estado (`domain/model/EstadoCancelacion.java`). Los estados que existen hoy son:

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

El proyecto usa arquitectura hexagonal: la petición entra por un adaptador, pasa por un puerto de entrada (caso de uso), lo implementa un servicio, y el servicio habla con la base de datos a través de un puerto de salida. Todo está en `src/main/java/co/cordillera/cancelaciones`:

```
CancelacionController -> ReversionUseCase -> ReversionService -> CancelacionRepositoryPort -> CancelacionJpaRepository -> base de datos
infrastructure/          application/        application/        application/                 infrastructure/
adapter/in/web           port/in             service             port/out                     adapter/out/persistence
```

Los errores los convierte `infrastructure/adapter/in/web/ManejadorErrores.java` en respuestas HTTP.

### Paso 1. Agregar el estado nuevo (dominio)

Archivo: `domain/model/EstadoCancelacion.java`. Agrega el valor `REVERTIDA`:

```java
public enum EstadoCancelacion {
    CALCULADA, CERRADA, EN_PROCESO, PAGADA, FALLIDA, REVERTIDA
}
```

Es un valor del enum, no una entidad nueva. La columna `estado` es `VARCHAR(12)`: `REVERTIDA` tiene 9 caracteres, cabe.

Revisa los lugares que usan los estados para decidir qué pasa con `REVERTIDA`:

- `application/service/DevolucionService.java`: `RESERVABLES` solo tiene CALCULADA y FALLIDA, así que una cancelación revertida **no se puede pagar** (el `UPDATE` no afecta ninguna fila). Aun así, agrega una prueba que lo confirme (paso 8).
- Busca otros usos con `grep -rn "EstadoCancelacion" src/main`.

Si lo necesitas, agrega un método en `domain/model/Cancelacion.java`, igual que los otros cambios de estado (`marcarPagada`, `marcarFallida`), para tener el objeto actualizado en memoria. El dominio no puede importar Spring (ver las reglas de ArchUnit al final).

### Paso 2. Crear el caso de uso (puerto de entrada)

Carpeta: `application/port/in/`. Crea `ReversionUseCase.java`, con la misma forma que `PagarDevolucionUseCase`:

```java
public interface ReversionUseCase {

    Cancelacion revertir(String idCancelacion);
}
```

No necesita un comando porque el endpoint no recibe cuerpo. El controlador solo conocerá esta interfaz.

### Paso 3. Agregar el método al puerto de salida y a su adaptador (persistencia)

Aquí hay que cambiar **dos** archivos.

El problema: mientras alguien revierte, otro puede estar pagando. Si el servicio hace "leer el estado, ver que es CALCULADA, y luego guardar REVERTIDA", entre las dos acciones el pago puede haber empezado. Resultado: una cancelación revertida y pagada a la vez. La solución es la misma que usa `reservarPago`: **un `UPDATE` con condición**. La base de datos lo ejecuta como una sola operación y dice cuántas filas cambió.

a) El puerto, `application/port/out/CancelacionRepositoryPort.java`. Agrega la firma, sin anotaciones de Spring (junto a `reservarPago`):

```java
int revertir(String id, EstadoCancelacion nuevo, Collection<EstadoCancelacion> revertibles);
```

b) El adaptador JPA, `infrastructure/adapter/out/persistence/CancelacionJpaRepository.java`. Esta interface de Spring Data ya extiende el puerto, así que solo tiene que declarar el método con su consulta, igual que `reservarPago`:

```java
@Override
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

### Paso 4. Crear el servicio (application.service)

Crea `application/service/ReversionService.java`. Implementa `ReversionUseCase`, lleva `@Service` y recibe sus dependencias por constructor. Solo usa el puerto `CancelacionRepositoryPort`, nunca `CancelacionJpaRepository` (ArchUnit lo prohíbe):

1. Busca la cancelación con `cancelacionRepository.buscarConPoliza(id)`. Si no existe, lanza `NoEncontradoException("No existe la cancelación " + id)` (el manejador de errores la convierte en 404).
2. Ejecuta `revertir(id, REVERTIDA, EnumSet.of(CALCULADA, CERRADA))`.
3. Si devolvió `1`, vuelve a leer la cancelación con `buscarConPoliza` y devuélvela.
4. Si devolvió `0`, lanza `ReglaNegocioException` con un mensaje claro según el estado que se lee (por ejemplo "La cancelación ya fue pagada o está en proceso de pago" o "La cancelación ya fue revertida"). Se convierte en 422.

Reglas de estilo del proyecto:

- No pongas `@Transactional` alrededor de llamadas HTTP. En este endpoint no hay llamada a PagosRed (salvo el caso opcional de `FALLIDA`), así que una transacción corta basta; usa el mismo `TransactionTemplate` que `DevolucionService` o un `@Transactional` solo en el método que toca la base.
- Los mensajes de error no deben incluir documentos, cuentas ni datos internos.

**Caso opcional `FALLIDA`.** Si decides soportarlo: primero llama a `pasarelaPagos.buscarPorReferencia(referencia)` del puerto `PasarelaPagosPort` (con la referencia guardada en la cancelación). Si la lista no está vacía, responde 422. Si la consulta falla (`PasarelaPagosException`: timeout, 5xx), responde 422 también: es mejor no revertir que revertir una cancelación que quizá se pagó. Si no hay transferencia, ejecuta el `UPDATE` con `FALLIDA` entre los estados revertibles. Esa llamada va **fuera** de la transacción, igual que en `DevolucionService`.

### Paso 5. Decidir qué pasa con la restricción única (datos)

En `schema.sql` la tabla `cancelacion` tiene `UNIQUE (placa, vigencia_desde)`: un vehículo se cancela una sola vez por vigencia. Una cancelación `REVERTIDA` sigue ocupando esa fila. Hay que decidir qué quiere el negocio:

| Opción | Qué hace | Ventaja | Costo |
|---|---|---|---|
| A. La revertida sigue contando (la más simple) | No se toca la base. El vehículo no se puede volver a cancelar en esa vigencia. | Cero cambios de esquema; no hay riesgo de dos cancelaciones activas | Si fue un error, no se puede crear otra cancelación para el vehículo hasta la siguiente vigencia |
| B. La revertida libera el vehículo | La restricción deja de contar las filas revertidas, y la consulta previa `existsByVehiculoPlacaAndFechaEfectivaBetween` también las ignora. | Permite cancelar de nuevo | Hay que cambiar el esquema y las dos reglas a la vez |

Para la opción B, en PostgreSQL 16 se usa un índice único parcial (`CREATE UNIQUE INDEX ... ON cancelacion (placa, vigencia_desde) WHERE estado <> 'REVERTIDA'`). H2 no lo soporta de la misma forma, así que habría que decidir cómo mantener el mismo comportamiento en las pruebas (por ejemplo, borrar la restricción y validar en el servicio, con el riesgo de carrera que eso tiene). Por eso la recomendación para una primera versión es la **opción A**; anota la decisión en `DECISIONES.md`.

En cualquier caso, la consulta `existsByVehiculoPlacaAndFechaEfectivaBetween` de `CancelacionService` sigue cumpliendo la regla "una sola vez por vigencia" con la opción A.

### Paso 6. Agregar el endpoint (adapter.in.web)

Archivo: `infrastructure/adapter/in/web/CancelacionController.java`. Inyecta `ReversionUseCase` (el puerto, no el servicio) por el constructor y agrega:

```java
@PostMapping("/{id}/reversion")
public CancelacionRespuesta revertir(@PathVariable String id) {
    return CancelacionRespuesta.de(reversionUseCase.revertir(id));
}
```

- No necesita cuerpo.
- La respuesta reutiliza `CancelacionRespuesta` (en `adapter/in/web/dto`), que ya enmascara el documento y la cuenta. **No crees otro DTO que devuelva datos sin enmascarar.**
- Si el portal manda `X-Request-Id`, puedes reutilizar el mismo manejo del MDC que tiene `pagar` para que el log quede rastreable.

Códigos HTTP:

| Código | Cuándo |
|---|---|
| 200 | La cancelación quedó `REVERTIDA` |
| 404 | La cancelación no existe |
| 422 | El estado no permite revertir (`EN_PROCESO`, `PAGADA`, `FALLIDA` sin confirmar, ya `REVERTIDA`) |
| 500 | Error no previsto, con el mensaje fijo `Error interno` |

### Paso 7. Errores (adapter.in.web)

`infrastructure/adapter/in/web/ManejadorErrores.java` ya convierte `NoEncontradoException` en 404 y `ReglaNegocioException` en 422, con el cuerpo `{"error": "..."}`. Las dos excepciones viven en `domain/exception`. Si usas esas dos **no tienes que cambiar nada** en este archivo. Solo tendrías que tocarlo si inventas una excepción nueva (y entonces la excepción debe estar en `domain.exception` o en `application.port.in`, porque el manejador solo puede depender de esas capas).

### Paso 8. Pruebas (patrón AAA)

Todas las pruebas del proyecto siguen el patrón **Arrange - Act - Assert** (preparar, ejecutar, verificar) y se llaman `debe..._cuando...`.

**Pruebas del servicio** (`src/test/java/co/cordillera/cancelaciones/application/service/ReversionServiceTest.java`). Se hacen con Mockito, como `DevolucionServiceTest`: en `@BeforeEach` se crea `mock(CancelacionRepositoryPort.class)` y se construye el servicio con él. **No se levanta Spring ni una base de datos**: se simula el puerto de salida.

| Prueba | Preparar | Verificar |
|---|---|---|
| `debeRevertir_cuandoEstaCalculada` | el mock de `revertir` devuelve 1 | estado `REVERTIDA` |
| `debeRevertir_cuandoEstaCerrada` | el mock de `revertir` devuelve 1 | estado `REVERTIDA` |
| `debeResponder422_cuandoEstaPagada` | `revertir` devuelve 0 y `buscarConPoliza` entrega la cancelación `PAGADA` | `ReglaNegocioException` |
| `debeResponder422_cuandoEstaEnProceso` | `revertir` devuelve 0 y está `EN_PROCESO` | `ReglaNegocioException`; **nunca** se llama a `PasarelaPagosPort` (`verifyNoInteractions`) |
| `debeResponder422_cuandoYaEstaRevertida` | `revertir` devuelve 0 y está `REVERTIDA` | `ReglaNegocioException` |
| `debeResponder404_cuandoNoExiste` | `buscarConPoliza` devuelve `Optional.empty()` | `NoEncontradoException` |

Una prueba extra, del lado del pago: `debeResponder422_cuandoSePagaUnaCancelacionRevertida` en `DevolucionServiceTest` o en una prueba de flujo.

**Pruebas del controlador** (`src/test/java/co/cordillera/cancelaciones/infrastructure/adapter/in/web/`, con `MockMvc`, como `CancelacionControllerTest`):

1. Crea una cancelación con `POST /cancelaciones` y revierte con `POST /cancelaciones/{id}/reversion` y espera 200 con `"estado":"REVERTIDA"`.
2. Revierte una cancelación que no existe y espera 404.
3. Revierte dos veces la misma y espera 200 y luego 422.
4. Intenta pagar (`/devolucion`) una cancelación revertida y espera 422.

**Prueba de concurrencia (recomendada).** Lanza varios hilos que revierten la misma cancelación a la vez: exactamente uno debe recibir 200 y los demás 422. Si el pago y la reversión compiten, solo uno de los dos debe ganar: nunca una cancelación pagada y revertida a la vez.

Recuerda que los tests usan un `Clock` fijo (2026-11-27) y que `CancelacionControllerTest` usa `@DirtiesContext` para que la base de datos no se mezcle entre pruebas.

### Qué reglas de ArchUnit debes respetar

La prueba `src/test/java/co/cordillera/cancelaciones/architecture/ArquitecturaHexagonalTest.java` corre con `./gradlew test` y falla si rompes alguna de estas reglas:

1. `domain` no depende de Spring (`org.springframework..`), ni de `application`, ni de `infrastructure`. Por eso `EstadoCancelacion` y `Cancelacion` no pueden importar clases de Spring.
2. `application` (servicios y puertos) no depende de `infrastructure`, ni de `org.springframework.web..`, ni de `org.springframework.data..`. Por eso `ReversionService` usa `CancelacionRepositoryPort` y no `CancelacionJpaRepository`, y no importa DTO web.
3. `infrastructure.adapter.in.web` no depende de `application.service`, de `application.port.out` ni de `infrastructure.adapter.out`. Por eso el controlador usa `ReversionUseCase` y no `ReversionService`.
4. Fuera de `infrastructure` nadie usa el cliente de PagosRed ni Spring Data.

Si la prueba falla, el mensaje dice qué clase importó lo que no debía. La solución casi siempre es depender de un puerto en lugar de la clase concreta.

## 3. Lista de verificación final

- [ ] `EstadoCancelacion` tiene `REVERTIDA` y la columna `estado` la acepta.
- [ ] `revertir` está en el puerto `CancelacionRepositoryPort` y en `CancelacionJpaRepository`, como `UPDATE` condicional que devuelve el número de filas.
- [ ] Existen `ReversionUseCase` (`application/port/in`), `ReversionService` (`application/service`) y la ruta en `CancelacionController`.
- [ ] Solo `CALCULADA` y `CERRADA` se revierten (y `FALLIDA` únicamente con la consulta a PagosRed vacía).
- [ ] `EN_PROCESO` y `PAGADA` responden 422; una cancelación que no existe responde 404.
- [ ] Una cancelación `REVERTIDA` no se puede pagar (422 o `UPDATE` de 0 filas) y no se llama a PagosRed.
- [ ] La respuesta usa `CancelacionRespuesta` (datos enmascarados) y los logs no tienen documentos ni cuentas.
- [ ] Decidiste qué pasa con `UNIQUE (placa, vigencia_desde)` y lo escribiste en `DECISIONES.md`.
- [ ] Hay pruebas de servicio, de controlador y de concurrencia, con el patrón AAA.
- [ ] `./gradlew test` pasa completo, incluidas las 4 reglas de ArchUnit.
- [ ] Actualizaste la tabla de endpoints del `README.md`.
- [ ] El commit es pequeño y tiene un mensaje claro, por ejemplo `feat(reversion): anular cancelaciones no pagadas`.
