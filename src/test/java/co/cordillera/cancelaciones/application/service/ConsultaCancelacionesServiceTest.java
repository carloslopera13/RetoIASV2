package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ConsultaCancelacionesServiceTest {

    private static final String INSERTAR = "INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, "
            + "fecha_solicitud, fecha_efectiva, valor_devolucion, estado) VALUES (:id, :placa, :vigencia, "
            + "'SOLICITUD_TOMADOR', :solicitud, :solicitud, :valor, :estado)";

    @Autowired
    private ConsultaCancelacionesService consultaService;

    @Autowired
    private DatabaseClient db;

    @BeforeEach
    void prepararCancelaciones() {
        StepVerifier.create(Flux.concat(
                        insertar("T-1", "SNR377", "2026-02-01", "2026-11-03", 400L, "CALCULADA"),
                        insertar("T-2", "SNR204", "2026-02-01", "2026-11-18", 900L, "PAGADA"),
                        insertar("T-3", "SNR204", "2025-02-01", "2025-05-10", 100L, "CERRADA"),
                        insertar("T-4", "TXB150", "2026-06-15", "2026-11-10", 700L, "CALCULADA")))
                .expectNextCount(4)
                .verifyComplete();
    }

    @AfterEach
    void limpiar() {
        StepVerifier.create(db.sql("DELETE FROM cancelacion WHERE id LIKE 'T-%'").fetch().rowsUpdated())
                .expectNext(4L)
                .verifyComplete();
    }

    private Mono<Long> insertar(String id, String placa, String vigencia, String solicitud, Long valor, String estado) {
        return db.sql(INSERTAR).bind("id", id).bind("placa", placa).bind("vigencia", LocalDate.parse(vigencia))
                .bind("solicitud", LocalDate.parse(solicitud)).bind("valor", valor).bind("estado", estado)
                .fetch().rowsUpdated();
    }

    @Test
    void debeDevolverSoloLasCancelacionesDeLaPolizaOrdenadasPorFechaDeSolicitud_cuandoNoHayRango() {
        var poliza = "FL-420017";

        var resultado = consultaService.porPoliza(poliza, null, null);

        StepVerifier.create(resultado)
                .assertNext(vista -> assertThat(vista.id()).isEqualTo("T-3"))
                .assertNext(vista -> assertThat(vista.id()).isEqualTo("T-1"))
                .expectNext(new CancelacionResumenVista("T-2", "SNR204", "SOLICITUD_TOMADOR",
                        LocalDate.parse("2026-11-18"), LocalDate.parse("2026-11-18"), 900L, "PAGADA"))
                .verifyComplete();
    }

    @Test
    void debeFiltrarPorElRangoInclusivoDeFechaDeSolicitud_cuandoSeIndicanDesdeYHasta() {
        var desde = LocalDate.parse("2026-11-03");
        var hasta = LocalDate.parse("2026-11-17");

        var resultado = consultaService.porPoliza("FL-420017", desde, hasta).map(CancelacionResumenVista::id);

        StepVerifier.create(resultado).expectNext("T-1").verifyComplete();
    }

    @Test
    void debeAplicarSoloElLimiteIndicado_cuandoSoloSeIndicaDesde() {
        var desde = LocalDate.parse("2026-11-18");

        var resultado = consultaService.porPoliza("FL-420017", desde, null).map(CancelacionResumenVista::id);

        StepVerifier.create(resultado).expectNext("T-2").verifyComplete();
    }

    @Test
    void debeDevolverFlujoVacio_cuandoLaPolizaNoTieneCancelaciones() {
        var poliza = "AU-311208";

        var resultado = consultaService.porPoliza(poliza, null, null);

        StepVerifier.create(resultado).verifyComplete();
    }
}
