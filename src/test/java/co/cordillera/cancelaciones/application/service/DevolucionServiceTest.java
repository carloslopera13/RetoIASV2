package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.domain.model.Motivo;
import co.cordillera.cancelaciones.domain.model.Poliza;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.CancelacionRespuesta;
import co.cordillera.cancelaciones.application.port.in.PagarDevolucionCommand;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosException;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosPort;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;
import co.cordillera.cancelaciones.domain.exception.NoEncontradoException;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DevolucionServiceTest {

    private static final String ID = "C-26-0002";
    private static final String REFERENCIA = "DEVC260002";
    private static final Poliza POLIZA = new Poliza("AU-310045", "individual", "Mariana Ospina Vélez",
            "CC 1036625417", LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28));
    private static final Vehiculo VEHICULO = new Vehiculo("JKM482", POLIZA, "Mazda 3", 2024, 3_650_000L, null, null);
    private static final PagarDevolucionCommand DEL_TOMADOR = solicitud("CC", "1036625417");

    private CancelacionRepositoryPort repositorio;
    private PasarelaPagosPort pagosRed;
    private DevolucionService servicio;
    private Cancelacion cancelacion;

    @BeforeEach
    void preparar() {
        repositorio = mock(CancelacionRepositoryPort.class);
        pagosRed = mock(PasarelaPagosPort.class);
        TransactionalOperator transaccion = mock(TransactionalOperator.class);
        when(transaccion.transactional(any(Mono.class))).thenAnswer(i -> i.getArgument(0));
        servicio = new DevolucionService(repositorio, pagosRed, transaccion);
        cancelacion = new Cancelacion(ID, VEHICULO, Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), 1_000_000L);
        when(repositorio.buscarConPoliza(ID)).thenReturn(Mono.just(cancelacion));
        when(repositorio.actualizar(any(Cancelacion.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
    }

    @Test
    void debePagarConReferenciaDeterminista_cuandoPagosRedConfirma() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(Mono.just(1));
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.confirmada(
                new TransferenciaConfirmada("TR-1", REFERENCIA, "EN_PROCESO", 1_000_000L))));
        ArgumentCaptor<SolicitudTransferencia> enviada = ArgumentCaptor.forClass(SolicitudTransferencia.class);

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
            assertThat(valor.getIdTransferencia()).isEqualTo("TR-1");
            assertThat(valor.getReferenciaPago()).isEqualTo(REFERENCIA);
        }).verifyComplete();
        verify(pagosRed).transferir(enviada.capture());
        assertThat(enviada.getValue().referencia()).isEqualTo(REFERENCIA).hasSizeLessThanOrEqualTo(20);
    }

    @Test
    void debeQuedarEnProcesoConLaReferencia_cuandoPagosRedNoConfirma() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(Mono.just(1));
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.incierta()));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.EN_PROCESO);
            assertThat(valor.getReferenciaPago()).isEqualTo(REFERENCIA);
        }).verifyComplete();
    }

    @Test
    void debeQuedarFallida_cuandoPagosRedRechazaDeFormaDefinitiva() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(Mono.just(1));
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.rechazada()));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.FALLIDA);
            assertThat(valor.getReferenciaPago()).isEqualTo(REFERENCIA);
        }).verifyComplete();
    }

    @Test
    void noDebeLlamarAPagosRed_cuandoElReenvioEncuentraLaCancelacionPagada() {
        cancelacion.marcarPagada(REFERENCIA, "TR-1");
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(Mono.just(0));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
            assertThat(valor.getIdTransferencia()).isEqualTo("TR-1");
        }).verifyComplete();
        verifyNoInteractions(pagosRed);
    }

    @Test
    void debeMarcarPagadaSinCrearOtra_cuandoEstaEnProcesoYLaReferenciaYaExisteEnPagosRed() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(Mono.just(0));
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Mono.just(
                new TransferenciaConfirmada("TR-7", REFERENCIA, "EN_PROCESO", 1_000_000L)));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
            assertThat(valor.getIdTransferencia()).isEqualTo("TR-7");
        }).verifyComplete();
        verify(pagosRed, never()).transferir(any());
    }

    @Test
    void debeReenviarConLaMismaReferenciaYQuedarPagada_cuandoEstaEnProcesoYPagosRedNoLaTiene() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(Mono.just(0));
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Mono.empty());
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.confirmada(
                new TransferenciaConfirmada("TR-5", REFERENCIA, "EN_PROCESO", 1_000_000L))));
        ArgumentCaptor<SolicitudTransferencia> enviada = ArgumentCaptor.forClass(SolicitudTransferencia.class);

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
            assertThat(valor.getIdTransferencia()).isEqualTo("TR-5");
        }).verifyComplete();
        verify(pagosRed, times(1)).transferir(enviada.capture());
        assertThat(enviada.getValue().referencia()).isEqualTo(REFERENCIA);
    }

    @Test
    void debeQuedarPagadaConElIdExistente_cuandoEstaEnProcesoYElReenvioRecibe409() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(Mono.just(0));
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Mono.empty());
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.confirmada(
                new TransferenciaConfirmada("TR-EXISTENTE", REFERENCIA, "EN_PROCESO", 1_000_000L))));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
            assertThat(valor.getIdTransferencia()).isEqualTo("TR-EXISTENTE");
        }).verifyComplete();
        verify(pagosRed, times(1)).transferir(any());
    }

    @Test
    void debeQuedarEnProcesoSinReenviar_cuandoEstaEnProcesoYLaConsultaAPagosRedFalla() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(Mono.just(0));
        when(pagosRed.buscarPorReferencia(REFERENCIA))
                .thenReturn(Mono.error(new PasarelaPagosException("sin respuesta", REFERENCIA, null)));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.EN_PROCESO);
            assertThat(valor.getIdTransferencia()).isNull();
        }).verifyComplete();
        verify(pagosRed, never()).transferir(any());
    }

    @Test
    void debeReconciliarAntesDeReintentar_cuandoLaCancelacionEstabaFallida() {
        cancelacion.marcarFallida(REFERENCIA);
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(Mono.just(1));
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Mono.just(
                new TransferenciaConfirmada("TR-9", REFERENCIA, "EN_PROCESO", 1_000_000L)));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).assertNext(valor -> {
            assertThat(valor.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        }).verifyComplete();
        verify(pagosRed, never()).transferir(any());
    }

    @Test
    void debeResponder422SinLlamarAPagosRed_cuandoElBeneficiarioNoEsElTomador() {
        PagarDevolucionCommand deOtro = solicitud("CC", "79999999");

        Mono<Cancelacion> resultado = servicio.pagar(ID, deOtro);

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
        verifyNoInteractions(pagosRed);
        verify(repositorio, never()).reservarPago(anyString(), anyString(), any(), any());
    }

    @Test
    void debeResponder422SinLlamarAPagosRed_cuandoLaCancelacionEstaCerrada() {
        Cancelacion cerrada = new Cancelacion(ID, VEHICULO, Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), 0L);
        when(repositorio.buscarConPoliza(ID)).thenReturn(Mono.just(cerrada));

        Mono<Cancelacion> resultado = servicio.pagar(ID, DEL_TOMADOR);

        StepVerifier.create(resultado).expectError(ReglaNegocioException.class).verify();
        verifyNoInteractions(pagosRed);
    }

    @Test
    void noDebeExponerDocumentoNiCuentaCompletos_cuandoSeArmaLaRespuestaYElLog() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(Mono.just(1));
        when(pagosRed.transferir(any())).thenReturn(Mono.just(ResultadoTransferencia.incierta()));
        ArgumentCaptor<SolicitudTransferencia> enviada = ArgumentCaptor.forClass(SolicitudTransferencia.class);

        Mono<CancelacionRespuesta> respuesta = servicio.pagar(ID, DEL_TOMADOR).map(CancelacionRespuesta::de);

        StepVerifier.create(respuesta).assertNext(valor -> {
            assertThat(valor.beneficiarioDocumento()).isEqualTo("****5417");
            assertThat(valor.cuentaNumero()).isEqualTo("****0915");
        }).verifyComplete();
        verify(pagosRed).transferir(enviada.capture());
        assertThat(enviada.getValue().toString()).doesNotContain("1036625417").doesNotContain("48127730915");
    }

    private static PagarDevolucionCommand solicitud(String tipo, String numero) {
        return new PagarDevolucionCommand(
                new PagarDevolucionCommand.Beneficiario(tipo, numero, "Mariana Ospina Vélez"),
                new PagarDevolucionCommand.Cuenta("Banco de Bogota", "ahorros", "48127730915"));
    }
}
