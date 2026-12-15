# cancelaciones-autos

Servicio de cancelaciones de pólizas de autos y devolución de prima no devengada. Versión 0.4.0, construida por el equipo de Canales Digitales.

## Requisitos

- JDK 21 (Gradle se descarga solo con el wrapper)

## Comandos

```bash
./gradlew test         # pruebas (Windows: .\gradlew.bat test)
./gradlew bootRun      # arranca en http://localhost:8080 (Windows: .\gradlew.bat bootRun)
```

La base de datos local es H2 en memoria; se crea con `src/main/resources/schema.sql` y se carga con `src/main/resources/data.sql` en cada arranque.

## Endpoints

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/cancelaciones` | Registra la cancelación de un vehículo y calcula la devolución |
| POST | `/cancelaciones/{id}/devolucion` | Paga la devolución al beneficiario por PagosRed |
| GET | `/polizas/{numero}/cancelaciones?desde=&hasta=` | Cancelaciones de una póliza |
| GET | `/actuator/health` | Estado del servicio |

## PagosRed

En local, el servicio usa el simulador incluido en `/simulador/pagosred` (paquete `simulador`). En producción, `pagosred.base-url` apunta a PagosRed ACH.

## Estructura

```
src/main/java/co/cordillera/cancelaciones
  config/        reloj del sistema
  dominio/       entidades JPA
  repositorio/   repositorios Spring Data
  servicio/      reglas de negocio
  integracion/   cliente de PagosRed
  web/           controladores REST y DTO
  simulador/     simulador local de PagosRed
```
