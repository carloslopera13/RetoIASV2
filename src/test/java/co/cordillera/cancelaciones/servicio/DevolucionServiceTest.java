package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.dominio.EstadoCancelacion;
import co.cordillera.cancelaciones.dominio.Motivo;
import co.cordillera.cancelaciones.dominio.Poliza;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import co.cordillera.cancelaciones.integracion.PagosRedClient;
import co.cordillera.cancelaciones.integracion.PagosRedException;
import co.cordillera.cancelaciones.integracion.ResultadoTransferencia;
import co.cordillera.cancelaciones.integracion.TransferenciaRequest;
import co.cordillera.cancelaciones.integracion.TransferenciaResponse;
import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.web.dto.CancelacionRespuesta;
import co.cordillera.cancelaciones.web.dto.SolicitudDevolucion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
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
    private static final SolicitudDevolucion DEL_TOMADOR = solicitud("CC", "1036625417");

    private CancelacionRepository repositorio;
    private PagosRedClient pagosRed;
    private DevolucionService servicio;
    private Cancelacion cancelacion;

    @BeforeEach
    void preparar() {
        repositorio = mock(CancelacionRepository.class);
        pagosRed = mock(PagosRedClient.class);
        servicio = new DevolucionService(repositorio, pagosRed, mock(PlatformTransactionManager.class));
        cancelacion = new Cancelacion(ID, VEHICULO, Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), 1_000_000L);
        when(repositorio.buscarConPoliza(ID)).thenReturn(Optional.of(cancelacion));
    }

    @Test
    void debePagarConReferenciaDeterminista_cuandoPagosRedConfirma() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(1);
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.confirmada(
                new TransferenciaResponse("TR-1", REFERENCIA, "EN_PROCESO", 1_000_000L)));
        ArgumentCaptor<TransferenciaRequest> enviada = ArgumentCaptor.forClass(TransferenciaRequest.class);

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed).transferir(enviada.capture());
        assertThat(enviada.getValue().referencia()).isEqualTo(REFERENCIA).hasSizeLessThanOrEqualTo(20);
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        assertThat(resultado.getIdTransferencia()).isEqualTo("TR-1");
        assertThat(resultado.getReferenciaPago()).isEqualTo(REFERENCIA);
    }

    @Test
    void debeQuedarEnProcesoConLaReferencia_cuandoPagosRedNoConfirma() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(1);
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.incierta());

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.EN_PROCESO);
        assertThat(resultado.getReferenciaPago()).isEqualTo(REFERENCIA);
    }

    @Test
    void debeQuedarFallida_cuandoPagosRedRechazaDeFormaDefinitiva() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(1);
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.rechazada());

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.FALLIDA);
        assertThat(resultado.getReferenciaPago()).isEqualTo(REFERENCIA);
    }

    @Test
    void noDebeLlamarAPagosRed_cuandoElReenvioEncuentraLaCancelacionPagada() {
        cancelacion.marcarPagada(REFERENCIA, "TR-1");
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(0);

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verifyNoInteractions(pagosRed);
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        assertThat(resultado.getIdTransferencia()).isEqualTo("TR-1");
    }

    @Test
    void debeMarcarPagadaSinCrearOtra_cuandoEstaEnProcesoYLaReferenciaYaExisteEnPagosRed() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(0);
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Optional.of(
                new TransferenciaResponse("TR-7", REFERENCIA, "EN_PROCESO", 1_000_000L)));

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed, never()).transferir(any());
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        assertThat(resultado.getIdTransferencia()).isEqualTo("TR-7");
    }

    @Test
    void debeReenviarConLaMismaReferenciaYQuedarPagada_cuandoEstaEnProcesoYPagosRedNoLaTiene() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(0);
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Optional.empty());
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.confirmada(
                new TransferenciaResponse("TR-5", REFERENCIA, "EN_PROCESO", 1_000_000L)));
        ArgumentCaptor<TransferenciaRequest> enviada = ArgumentCaptor.forClass(TransferenciaRequest.class);

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed, times(1)).transferir(enviada.capture());
        assertThat(enviada.getValue().referencia()).isEqualTo(REFERENCIA);
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        assertThat(resultado.getIdTransferencia()).isEqualTo("TR-5");
    }

    @Test
    void debeQuedarPagadaConElIdExistente_cuandoEstaEnProcesoYElReenvioRecibe409() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(0);
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Optional.empty());
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.confirmada(
                new TransferenciaResponse("TR-EXISTENTE", REFERENCIA, "EN_PROCESO", 1_000_000L)));

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed, times(1)).transferir(any());
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
        assertThat(resultado.getIdTransferencia()).isEqualTo("TR-EXISTENTE");
    }

    @Test
    void debeQuedarEnProcesoSinReenviar_cuandoEstaEnProcesoYLaConsultaAPagosRedFalla() {
        cancelacion.reservarPago(REFERENCIA);
        when(repositorio.reservarPago(anyString(), anyString(), any(), any())).thenReturn(0);
        when(pagosRed.buscarPorReferencia(REFERENCIA))
                .thenThrow(new PagosRedException("sin respuesta", REFERENCIA, null));

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed, never()).transferir(any());
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.EN_PROCESO);
        assertThat(resultado.getIdTransferencia()).isNull();
    }

    @Test
    void debeReconciliarAntesDeReintentar_cuandoLaCancelacionEstabaFallida() {
        cancelacion.marcarFallida(REFERENCIA);
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(1);
        when(pagosRed.buscarPorReferencia(REFERENCIA)).thenReturn(Optional.of(
                new TransferenciaResponse("TR-9", REFERENCIA, "EN_PROCESO", 1_000_000L)));

        Cancelacion resultado = servicio.pagar(ID, DEL_TOMADOR);

        verify(pagosRed, never()).transferir(any());
        assertThat(resultado.getEstado()).isEqualTo(EstadoCancelacion.PAGADA);
    }

    @Test
    void debeResponder422SinLlamarAPagosRed_cuandoElBeneficiarioNoEsElTomador() {
        SolicitudDevolucion deOtro = solicitud("CC", "79999999");

        Throwable error = catchThrowable(() -> servicio.pagar(ID, deOtro));

        assertThat(error).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(pagosRed);
        verify(repositorio, never()).reservarPago(anyString(), anyString(), any(), any());
    }

    @Test
    void debeResponder422SinLlamarAPagosRed_cuandoLaCancelacionEstaCerrada() {
        Cancelacion cerrada = new Cancelacion(ID, VEHICULO, Motivo.SOLICITUD_TOMADOR, LocalDate.of(2026, 11, 27),
                LocalDate.of(2026, 11, 27), 0L);
        when(repositorio.buscarConPoliza(ID)).thenReturn(Optional.of(cerrada));

        Throwable error = catchThrowable(() -> servicio.pagar(ID, DEL_TOMADOR));

        assertThat(error).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(pagosRed);
    }

    @Test
    void noDebeExponerDocumentoNiCuentaCompletos_cuandoSeArmaLaRespuestaYElLog() {
        when(repositorio.reservarPago(eq(ID), eq(REFERENCIA), eq(EstadoCancelacion.EN_PROCESO), any())).thenReturn(1);
        when(pagosRed.transferir(any())).thenReturn(ResultadoTransferencia.incierta());
        ArgumentCaptor<TransferenciaRequest> enviada = ArgumentCaptor.forClass(TransferenciaRequest.class);

        CancelacionRespuesta respuesta = CancelacionRespuesta.de(servicio.pagar(ID, DEL_TOMADOR));

        verify(pagosRed).transferir(enviada.capture());
        assertThat(respuesta.beneficiarioDocumento()).isEqualTo("****5417");
        assertThat(respuesta.cuentaNumero()).isEqualTo("****0915");
        assertThat(enviada.getValue().toString()).doesNotContain("1036625417").doesNotContain("48127730915");
    }

    private static SolicitudDevolucion solicitud(String tipo, String numero) {
        return new SolicitudDevolucion(
                new SolicitudDevolucion.Beneficiario(tipo, numero, "Mariana Ospina Vélez"),
                new SolicitudDevolucion.Cuenta("Banco de Bogota", "ahorros", "48127730915"));
    }
}
