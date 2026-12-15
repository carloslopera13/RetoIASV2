package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Motivo;
import co.cordillera.cancelaciones.dominio.Poliza;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * Calcula la devolución de la prima no devengada de un vehículo a la fecha efectiva de la cancelación.
 * Aritmética entera con un solo truncamiento al final (§4.3: las fracciones se descartan).
 */
@Component
public class CalculadoraDevolucion {

    private static final long DECIMOS_TOMADOR = 9;
    private static final long DECIMOS_REVOCACION = 10;
    private static final long DECIMOS_TOTALES = 10;
    private static final Set<String> PERDIDAS_TOTALES = Set.of("PTD", "HURTO");

    public long calcular(Vehiculo vehiculo, LocalDate fechaEfectiva, Motivo motivo) {
        Poliza poliza = vehiculo.getPoliza();
        if (huboPerdidaTotalEnLaVigencia(vehiculo, poliza)) {
            return 0;
        }
        long diasVigencia = ChronoUnit.DAYS.between(poliza.getVigenciaDesde(), poliza.getVigenciaHasta()) + 1;
        long diasCorridos = ChronoUnit.DAYS.between(poliza.getVigenciaDesde(), fechaEfectiva);
        long diasNoCorridos = diasVigencia - diasCorridos;
        long decimos = motivo == Motivo.REVOCACION_ASEGURADORA ? DECIMOS_REVOCACION : DECIMOS_TOMADOR;

        long devolucion = vehiculo.getPrimaAnual() * diasNoCorridos * decimos / (diasVigencia * DECIMOS_TOTALES);
        return Math.max(0, devolucion);
    }

    private boolean huboPerdidaTotalEnLaVigencia(Vehiculo vehiculo, Poliza poliza) {
        LocalDate fechaSiniestro = vehiculo.getSiniestroFecha();
        return vehiculo.getSiniestroTipo() != null
                && PERDIDAS_TOTALES.contains(vehiculo.getSiniestroTipo())
                && fechaSiniestro != null
                && !fechaSiniestro.isBefore(poliza.getVigenciaDesde())
                && !fechaSiniestro.isAfter(poliza.getVigenciaHasta());
    }
}
