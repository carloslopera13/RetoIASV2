package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;
import co.cordillera.cancelaciones.infrastructure.simulador.PagosRedSimuladorController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Prueba de contrato (REQ-026): el PagosRedClient real contra el simulador que reproduce el contrato de PagosRed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PagosRedContratoTest {

    @LocalServerPort
    private int puerto;

    @Autowired
    private RestTemplateBuilder builder;

    @Autowired
    private PagosRedSimuladorController simulador;

    private PagosRedClient cliente;

    @BeforeEach
    void preparar() {
        simulador.reiniciar();
        cliente = new PagosRedClient(builder, urlSimulador(), "cancelaciones-autos", "", Duration.ofMillis(500),
                Duration.ofMillis(1500), Clock.systemUTC());
    }

    @Test
    void debeCrearLaTransferenciaEnProceso_cuandoLaReferenciaEsNueva() {
        SolicitudTransferencia solicitud = transferencia("DEVC260101");

        ResultadoTransferencia resultado = cliente.transferir(solicitud);

        assertThat(resultado.tipo()).isEqualTo(ResultadoTransferencia.Tipo.CONFIRMADA);
        assertThat(resultado.transferencia().idTransferencia()).startsWith("TR-");
        assertThat(resultado.transferencia().estado()).isEqualTo("EN_PROCESO");
        assertThat(resultado.transferencia().referencia()).isEqualTo("DEVC260101");
    }

    @Test
    void debeDevolverLaTransferenciaExistenteSinDuplicar_cuandoLaReferenciaSeRepite() {
        TransferenciaConfirmada primera = cliente.transferir(transferencia("DEVC260102")).transferencia();

        ResultadoTransferencia repetida = cliente.transferir(transferencia("DEVC260102"));

        assertThat(repetida.tipo()).isEqualTo(ResultadoTransferencia.Tipo.CONFIRMADA);
        assertThat(repetida.transferencia().idTransferencia()).isEqualTo(primera.idTransferencia());
        assertThat(simulador.transferenciasRegistradas("DEVC260102")).isEqualTo(1);
    }

    @Test
    void debeQuedarInciertaYLuegoEncontrarUnaSola_cuandoPagosRedResponde504TrasRegistrarla() {
        SolicitudTransferencia solicitud = transferencia(PagosRedSimuladorControllerModos.REFERENCIA_504);

        ResultadoTransferencia resultado = cliente.transferir(solicitud);

        assertThat(resultado.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA);
        Optional<TransferenciaConfirmada> encontrada = cliente.buscarPorReferencia(solicitud.referencia());
        assertThat(encontrada).isPresent();
        assertThat(cliente.transferir(solicitud).transferencia().idTransferencia())
                .isEqualTo(encontrada.get().idTransferencia());
        assertThat(simulador.transferenciasRegistradas(solicitud.referencia())).isEqualTo(1);
    }

    @Test
    void debeCortarAlTimeoutDeLecturaYLuegoEncontrarlaPorReferencia_cuandoPagosRedTarda() {
        SolicitudTransferencia solicitud = transferencia(PagosRedSimuladorControllerModos.REFERENCIA_LENTA);
        long inicio = System.nanoTime();

        ResultadoTransferencia resultado = cliente.transferir(solicitud);

        long milisegundos = Duration.ofNanos(System.nanoTime() - inicio).toMillis();
        assertThat(resultado.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA);
        assertThat(milisegundos).isLessThan(2_000);
        assertThat(cliente.buscarPorReferencia(solicitud.referencia())).isPresent();
    }

    @Test
    void debeDevolverListaVacia_cuandoLaReferenciaNoExiste() {
        String referencia = "DEVNOEXISTE";

        Optional<TransferenciaConfirmada> encontrada = cliente.buscarPorReferencia(referencia);

        assertThat(encontrada).isEmpty();
    }

    @Test
    void debePedirUnSoloToken_cuandoSeHacenVariasTransferencias() {
        for (int i = 0; i < 12; i++) {
            cliente.transferir(transferencia("DEVTOKEN" + i));
        }

        int tokens = simulador.solicitudesTokenUltimoMinuto();

        assertThat(tokens).isEqualTo(1);
    }

    @Test
    void debeResponder429ConRetryAfter_cuandoSePidenMasDeDiezTokensEnUnMinuto() {
        RestTemplate http = builder.build();
        for (int i = 0; i < 10; i++) {
            http.postForEntity(urlSimulador() + "/oauth/token", formularioToken(), Map.class);
        }

        HttpClientErrorException error = catchThrowableOfType(
                () -> http.postForEntity(urlSimulador() + "/oauth/token", formularioToken(), Map.class),
                HttpClientErrorException.class);

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(error.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("60");
    }

    @Test
    void debeQuedarInciertaSinReintentar_cuandoElTokenRecibe429() {
        RestTemplate http = builder.build();
        for (int i = 0; i < 10; i++) {
            http.postForEntity(urlSimulador() + "/oauth/token", formularioToken(), Map.class);
        }

        ResultadoTransferencia resultado = cliente.transferir(transferencia("DEVC260103"));

        assertThat(resultado.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA);
        assertThat(simulador.transferenciasRegistradas("DEVC260103")).isZero();
    }

    @Test
    void debeResponder401_cuandoNoSeEnviaBearer() {
        RestTemplate http = builder.build();
        HttpHeaders cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);

        HttpClientErrorException error = catchThrowableOfType(() -> http.postForEntity(
                urlSimulador() + "/v1/transferencias", new HttpEntity<>(transferencia("DEVC260104"), cabeceras),
                Map.class), HttpClientErrorException.class);

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void debeQuedarRechazada_cuandoLaReferenciaPasaDeVeinteCaracteres() {
        SolicitudTransferencia solicitud = transferencia("DEV123456789012345678");

        ResultadoTransferencia resultado = cliente.transferir(solicitud);

        assertThat(resultado.tipo()).isEqualTo(ResultadoTransferencia.Tipo.RECHAZADA);
    }

    private String urlSimulador() {
        return "http://localhost:" + puerto + "/simulador/pagosred";
    }

    private static HttpEntity<LinkedMultiValueMap<String, String>> formularioToken() {
        HttpHeaders cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        LinkedMultiValueMap<String, String> formulario = new LinkedMultiValueMap<>();
        formulario.add("grant_type", "client_credentials");
        return new HttpEntity<>(formulario, cabeceras);
    }

    private static SolicitudTransferencia transferencia(String referencia) {
        return new SolicitudTransferencia(referencia,
                new SolicitudTransferencia.Beneficiario("CC", "1036625417", "Mariana Ospina Vélez"),
                new SolicitudTransferencia.Cuenta("Banco de Bogota", "ahorros", "48127730915"),
                1_000_000L, "Devolucion prima AU-310045");
    }

    private static final class PagosRedSimuladorControllerModos {
        static final String REFERENCIA_504 = "T504C260105";
        static final String REFERENCIA_LENTA = "TLENC260106";
    }
}
