package co.cordillera.cancelaciones.domain.service;

import co.cordillera.cancelaciones.domain.model.Motivo;
import co.cordillera.cancelaciones.domain.model.Poliza;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class CalculadoraDevolucionTest {

    private final CalculadoraDevolucion calculadora = new CalculadoraDevolucion();

    private static final Poliza AU_310045 = new Poliza("AU-310045", "individual", "Mariana Ospina Vélez",
            "CC 1036625417", LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28));
    private static final Poliza AU_310392 = new Poliza("AU-310392", "individual", "Jorge Iván Cardona Ruiz",
            "CC 70558213", LocalDate.of(2026, 1, 10), LocalDate.of(2027, 1, 9));
    private static final Poliza AU_311208 = new Poliza("AU-311208", "individual", "Daniela Henao Mesa",
            "CC 1152448901", LocalDate.of(2026, 7, 1), LocalDate.of(2027, 6, 30));
    private static final Poliza FL_420017 = new Poliza("FL-420017", "flota", "Expreso Cafetero de Carga S.A.S.",
            "NIT 900733514", LocalDate.of(2026, 2, 1), LocalDate.of(2027, 1, 31));
    private static final Poliza FL_420388 = new Poliza("FL-420388", "flota", "Distribuidora Antioqueña de Alimentos S.A.",
            "NIT 890912773", LocalDate.of(2026, 6, 15), LocalDate.of(2027, 6, 14));

    @Test
    void devuelvePrimaNoDevengadaPorSolicitudDelTomador_C26_0001() {
        Vehiculo vehiculo = new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 6, 10), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_138_400L);
    }

    @Test
    void noDevuelveNadaCuandoHuboPerdidaTotalPorDaniosEnLaVigencia_C26_0002() {
        Vehiculo vehiculo = new Vehiculo("JNV562", AU_310392, "Kia Picanto Zenith", 2022, 1_642_500L,
                "PTD", LocalDate.of(2026, 8, 3));

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 11, 20), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isZero();
    }

    @Test
    void devuelveSinRetencionPorRevocacionDeLaAseguradora_C26_0004() {
        Vehiculo vehiculo = new Vehiculo("SNR204", FL_420017, "International HV613", 2021, 9_855_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 11, 28), Motivo.REVOCACION_ASEGURADORA);

        assertThat(valor).isEqualTo(1_755_000L);
    }

    @Test
    void noDevuelveNadaCuandoHuboHurtoEnLaVigencia_C26_0005() {
        Vehiculo vehiculo = new Vehiculo("SNR377", FL_420017, "Chevrolet FRR", 2020, 5_110_000L,
                "HURTO", LocalDate.of(2026, 10, 2));

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 11, 3), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isZero();
    }

    @Test
    void devuelvePrimaNoDevengadaDeUnVehiculoDeFlota_C26_0006() {
        Vehiculo vehiculo = new Vehiculo("TXB150", FL_420388, "JAC N721", 2023, 4_380_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 12, 1), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_116_800L);
    }

    @Test
    void devuelveSinRetencionPorRevocacionEnFlota_C26_0008() {
        Vehiculo vehiculo = new Vehiculo("TXB611", FL_420388, "Hyundai HD78", 2019, 3_650_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 12, 7), Motivo.REVOCACION_ASEGURADORA);

        assertThat(valor).isEqualTo(1_900_000L);
    }

    @Test
    void unaPerdidaParcialNoCambiaLaDevolucion() {
        Vehiculo vehiculo = new Vehiculo("LDK907", AU_311208, "Volkswagen T-Cross Comfortline", 2023, 2_920_000L,
                "PPD", LocalDate.of(2026, 9, 12));

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 11, 25), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_920_000L * 218 * 9 / (365 * 10));
    }

    @Test
    void unaPerdidaTotalFueraDeLaVigenciaNoAnulaLaDevolucion() {
        Vehiculo vehiculo = new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L,
                "PTD", LocalDate.of(2026, 2, 1));

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2026, 6, 10), Motivo.SOLICITUD_TOMADOR);

        assertThat(valor).isEqualTo(2_138_400L);
    }

    @Test
    void elUltimoDiaDeLaVigenciaCuentaComoNoCorrido() {
        Vehiculo vehiculo = new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L, null, null);

        long valor = calculadora.calcular(vehiculo, LocalDate.of(2027, 2, 28), Motivo.REVOCACION_ASEGURADORA);

        assertThat(valor).isEqualTo(9_000L);
    }
}
