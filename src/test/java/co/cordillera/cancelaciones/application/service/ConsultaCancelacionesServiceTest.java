package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class ConsultaCancelacionesServiceTest {

    private static final String INSERTAR = "INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, "
            + "fecha_solicitud, fecha_efectiva, valor_devolucion, estado) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    @Autowired
    private ConsultaCancelacionesService consultaService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepararCancelaciones() {
        insertar("T-1", "SNR377", "2026-02-01", "2026-11-03", 400L, "CALCULADA");
        insertar("T-2", "SNR204", "2026-02-01", "2026-11-18", 900L, "PAGADA");
        insertar("T-3", "SNR204", "2025-02-01", "2025-05-10", 100L, "CERRADA");
        insertar("T-4", "TXB150", "2026-06-15", "2026-11-10", 700L, "CALCULADA");
    }

    private void insertar(String id, String placa, String vigencia, String solicitud, Long valor, String estado) {
        jdbcTemplate.update(INSERTAR, id, placa, LocalDate.parse(vigencia), "SOLICITUD_TOMADOR",
                LocalDate.parse(solicitud), LocalDate.parse(solicitud), valor, estado);
    }

    @Test
    void debeDevolverSoloLasCancelacionesDeLaPolizaOrdenadasPorFechaDeSolicitud_cuandoNoHayRango() {
        var poliza = "FL-420017";

        var resultado = consultaService.porPoliza(poliza, null, null);

        assertThat(resultado).extracting(CancelacionResumenVista::id).containsExactly("T-3", "T-1", "T-2");
        assertThat(resultado.get(2)).isEqualTo(new CancelacionResumenVista("T-2", "SNR204", "SOLICITUD_TOMADOR",
                LocalDate.parse("2026-11-18"), LocalDate.parse("2026-11-18"), 900L, "PAGADA"));
    }

    @Test
    void debeFiltrarPorElRangoInclusivoDeFechaDeSolicitud_cuandoSeIndicanDesdeYHasta() {
        var desde = LocalDate.parse("2026-11-03");
        var hasta = LocalDate.parse("2026-11-17");

        var resultado = consultaService.porPoliza("FL-420017", desde, hasta);

        assertThat(resultado).extracting(CancelacionResumenVista::id).containsExactly("T-1");
    }

    @Test
    void debeAplicarSoloElLimiteIndicado_cuandoSoloSeIndicaDesde() {
        var desde = LocalDate.parse("2026-11-18");

        var resultado = consultaService.porPoliza("FL-420017", desde, null);

        assertThat(resultado).extracting(CancelacionResumenVista::id).containsExactly("T-2");
    }

    @Test
    void debeDevolverListaVacia_cuandoLaPolizaNoTieneCancelaciones() {
        var poliza = "AU-311208";

        var resultado = consultaService.porPoliza(poliza, null, null);

        assertThat(resultado).isEmpty();
    }
}
