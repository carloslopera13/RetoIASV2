package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.domain.model.Motivo;
import co.cordillera.cancelaciones.domain.model.Poliza;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.application.port.out.VehiculoRepositoryPort;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import co.cordillera.cancelaciones.domain.service.CalculadoraDevolucion;
import co.cordillera.cancelaciones.application.port.in.RegistrarCancelacionCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CancelacionServiceTest {

    private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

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

    private final VehiculoRepositoryPort vehiculoRepository = mock(VehiculoRepositoryPort.class);
    private final CancelacionRepositoryPort cancelacionRepository = mock(CancelacionRepositoryPort.class);

    @BeforeEach
    void sinCancelacionPrevia() {
        when(cancelacionRepository.existsByVehiculoPlacaAndFechaEfectivaBetween(anyString(), any(), any()))
                .thenReturn(Mono.just(false));
    }

    private CancelacionService servicioEn(LocalDate fechaSolicitud) {
        Clock reloj = Clock.fixed(fechaSolicitud.atStartOfDay(BOGOTA).toInstant(), BOGOTA);
        when(cancelacionRepository.siguienteConsecutivo()).thenReturn(Mono.just(9L));
        when(cancelacionRepository.guardar(any(Cancelacion.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        return new CancelacionService(vehiculoRepository, cancelacionRepository, new CalculadoraDevolucion(), reloj);
    }

    private void existe(Vehiculo vehiculo) {
        when(vehiculoRepository.buscarPorPlaca(vehiculo.getPlaca())).thenReturn(Mono.just(vehiculo));
    }

    @Test
    void cierraSinDevolucionCuandoHuboPerdidaTotal_C26_0002() {
        existe(new Vehiculo("JNV562", AU_310392, "Kia Picanto Zenith", 2022, 1_642_500L, "PTD", LocalDate.of(2026, 8, 3)));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 20));

        Mono<Cancelacion> resultado = servicio.registrar(new RegistrarCancelacionCommand("JNV562", Motivo.SOLICITUD_TOMADOR, null));

        StepVerifier.create(resultado).assertNext(cancelacion -> {
            assertThat(cancelacion.getValorDevolucion()).isZero();
            assertThat(cancelacion.getEstado()).isEqualTo(EstadoCancelacion.CERRADA);
            assertThat(cancelacion.getFechaEfectiva()).isEqualTo(LocalDate.of(2026, 11, 20));
        }).verifyComplete();
    }

    @Test
    void rechazaFechaEfectivaAnteriorALaSolicitud_C26_0003() {
        existe(new Vehiculo("LDK907", AU_311208, "Volkswagen T-Cross Comfortline", 2023, 2_920_000L, "PPD", LocalDate.of(2026, 9, 12)));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 25));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("LDK907", Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 11, 1)));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
        verify(cancelacionRepository, never()).guardar(any());
    }

    @Test
    void revocacionTomaDiezDiasDespuesDeLaSolicitud_C26_0004() {
        existe(new Vehiculo("SNR204", FL_420017, "International HV613", 2021, 9_855_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 18));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("SNR204", Motivo.REVOCACION_ASEGURADORA, LocalDate.of(2026, 11, 18)));

        StepVerifier.create(resultado).assertNext(cancelacion -> {
            assertThat(cancelacion.getFechaEfectiva()).isEqualTo(LocalDate.of(2026, 11, 28));
            assertThat(cancelacion.getValorDevolucion()).isEqualTo(1_755_000L);
            assertThat(cancelacion.getEstado()).isEqualTo(EstadoCancelacion.CALCULADA);
        }).verifyComplete();
    }

    @Test
    void cierraSinDevolucionCuandoHuboHurto_C26_0005() {
        existe(new Vehiculo("SNR377", FL_420017, "Chevrolet FRR", 2020, 5_110_000L, "HURTO", LocalDate.of(2026, 10, 2)));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 3));

        Mono<Cancelacion> resultado = servicio.registrar(new RegistrarCancelacionCommand("SNR377", Motivo.SOLICITUD_TOMADOR, null));

        StepVerifier.create(resultado).assertNext(cancelacion -> {
            assertThat(cancelacion.getValorDevolucion()).isZero();
            assertThat(cancelacion.getEstado()).isEqualTo(EstadoCancelacion.CERRADA);
        }).verifyComplete();
    }

    @Test
    void aceptaFechaEfectivaPosteriorIndicadaPorElTomador_C26_0006() {
        existe(new Vehiculo("TXB150", FL_420388, "JAC N721", 2023, 4_380_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 10));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("TXB150", Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 12, 1)));

        StepVerifier.create(resultado).assertNext(cancelacion -> {
            assertThat(cancelacion.getFechaSolicitud()).isEqualTo(LocalDate.of(2026, 11, 10));
            assertThat(cancelacion.getFechaEfectiva()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(cancelacion.getValorDevolucion()).isEqualTo(2_116_800L);
            assertThat(cancelacion.getEstado()).isEqualTo(EstadoCancelacion.CALCULADA);
        }).verifyComplete();
    }

    @Test
    void rechazaUnaSegundaCancelacionEnLaMismaVigencia_C26_0007() {
        existe(new Vehiculo("GQT418", AU_310045, "Toyota Corolla Cross XEI", 2024, 3_285_000L, null, null));
        when(cancelacionRepository.existsByVehiculoPlacaAndFechaEfectivaBetween(
                "GQT418", LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28))).thenReturn(Mono.just(true));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 26));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("GQT418", Motivo.SOLICITUD_TOMADOR, null));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
        verify(cancelacionRepository, never()).guardar(any());
    }

    @Test
    void revocacionEnFlotaSinRetencion_C26_0008() {
        existe(new Vehiculo("TXB611", FL_420388, "Hyundai HD78", 2019, 3_650_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 27));

        Mono<Cancelacion> resultado = servicio.registrar(new RegistrarCancelacionCommand("TXB611", Motivo.REVOCACION_ASEGURADORA, null));

        StepVerifier.create(resultado).assertNext(cancelacion -> {
            assertThat(cancelacion.getFechaEfectiva()).isEqualTo(LocalDate.of(2026, 12, 7));
            assertThat(cancelacion.getValorDevolucion()).isEqualTo(1_900_000L);
            assertThat(cancelacion.getEstado()).isEqualTo(EstadoCancelacion.CALCULADA);
            assertThat(cancelacion.getId()).isEqualTo("C-26-0009");
        }).verifyComplete();
    }

    @Test
    void rechazaConReglaDeNegocioUnaPlacaInexistente() {
        when(vehiculoRepository.buscarPorPlaca(anyString())).thenReturn(Mono.empty());
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 27));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("ZZZ999", Motivo.SOLICITUD_TOMADOR, null));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
    }

    @Test
    void rechazaFechaEfectivaPosteriorAlFinDeLaVigencia() {
        existe(new Vehiculo("TXB150", FL_420388, "JAC N721", 2023, 4_380_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 10));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("TXB150", Motivo.SOLICITUD_TOMADOR, LocalDate.of(2027, 6, 15)));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
    }

    @Test
    void rechazaRevocacionCuyaFechaEfectivaQuedaFueraDeLaVigencia() {
        existe(new Vehiculo("SNR204", FL_420017, "International HV613", 2021, 9_855_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2027, 1, 25));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("SNR204", Motivo.REVOCACION_ASEGURADORA, null));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
    }

    @Test
    void rechazaFechaEfectivaAnteriorAlInicioDeLaVigencia() {
        existe(new Vehiculo("LDK907", AU_311208, "Volkswagen T-Cross Comfortline", 2023, 2_920_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 6, 20));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("LDK907", Motivo.SOLICITUD_TOMADOR, null));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
    }

    @Test
    void traduceLaViolacionDeLaRestriccionUnicaAReglaDeNegocio() {
        existe(new Vehiculo("TXB611", FL_420388, "Hyundai HD78", 2019, 3_650_000L, null, null));
        CancelacionService servicio = servicioEn(LocalDate.of(2026, 11, 27));
        when(cancelacionRepository.guardar(any(Cancelacion.class)))
                .thenReturn(Mono.error(new DataIntegrityViolationException("uk_cancelacion_placa_vigencia")));

        Mono<Cancelacion> resultado = servicio.registrar(
                new RegistrarCancelacionCommand("TXB611", Motivo.REVOCACION_ASEGURADORA, null));

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
    }
}
