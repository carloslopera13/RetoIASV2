package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Motivo;
import co.cordillera.cancelaciones.dominio.Poliza;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class CalculadoraDevolucionTest {

    private final CalculadoraDevolucion calculadora = new CalculadoraDevolucion();

    private static final Poliza AU_310045 = new Poliza("AU-310045", "individual", "Mariana Ospina Vélez",
            "CC 1036625417", LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28));
    private static final Poliza FL_420388 = new Poliza("FL-420388", "flota", "Distribuidora Antioqueña de Alimentos S.A.",
            "NIT 890912773", LocalDate.of(2026, 6, 15), LocalDate.of(2027, 6, 14));

    @Test
    void devuelvePrimaNoDevengadaPorSolicitudDelTomador() {
        Vehiculo vehiculo = new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 6, 10), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_136_152L);
    }

    @Test
    void devuelvePrimaNoDevengadaDeUnVehiculoDeFlota() {
        Vehiculo vehiculo = new Vehiculo("TXB150", FL_420388, "JAC N721", 2023, 4_380_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 12, 1), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_111_786L);
    }

    @Test
    void noHayDevolucionAlFinalDeLaVigencia() {
        Vehiculo vehiculo = new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2027, 2, 28), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isZero();
    }
}
