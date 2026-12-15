package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Motivo;
import co.cordillera.cancelaciones.dominio.Poliza;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Calcula la devolución de la prima no devengada de un vehículo a la fecha efectiva de la cancelación.
 */
@Component
public class CalculadoraDevolucion {

    private static final double PORCENTAJE_RETENCION = 0.10;

    public long calcular(Vehiculo vehiculo, LocalDate fechaEfectiva, Motivo motivo) {
        Poliza poliza = vehiculo.getPoliza();
        long diasVigencia = ChronoUnit.DAYS.between(poliza.getVigenciaDesde(), poliza.getVigenciaHasta());
        long diasCorridos = ChronoUnit.DAYS.between(poliza.getVigenciaDesde(), fechaEfectiva);
        long diasNoCorridos = diasVigencia - diasCorridos;

        double primaNoDevengada = vehiculo.getPrimaAnual() * ((double) diasNoCorridos / diasVigencia);
        double devolucion = primaNoDevengada * (1 - PORCENTAJE_RETENCION);
        return Math.max(0, Math.round(devolucion));
    }
}
