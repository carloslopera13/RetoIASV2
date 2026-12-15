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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PagosRedContratoTest {

    private static final String REFERENCIA_504 = "T504C260105";
    private static final String REFERENCIA_LENTA = "TLENC260106";

    @LocalServerPort
    private int puerto;

    @Autowired
    private WebClient.Builder builder;

    @Autowired
    private WebTestClient http;

    @Autowired
    private PagosRedSimuladorController simulador;

    private PagosRedClient cliente;

    @BeforeEach
    void preparar() {
        simulador.reiniciar();
        cliente = new PagosRedClient(builder, urlSimulador(), "cancelaciones-autos", "", Duration.ofMillis(500),
                Duration.ofMillis(1500));
    }

    @Test
    void debeCrearLaTransferenciaEnProceso_cuandoLaReferenciaEsNueva() {
        SolicitudTransferencia solicitud = transferencia("DEVC260101");

        Mono<ResultadoTransferencia> resultado = cliente.transferir(solicitud);

        StepVerifier.create(resultado)
                .assertNext(r -> {
                    assertThat(r.tipo()).isEqualTo(ResultadoTransferencia.Tipo.CONFIRMADA);
                    assertThat(r.transferencia().idTransferencia()).startsWith("TR-");
                    assertThat(r.transferencia().estado()).isEqualTo("EN_PROCESO");
                    assertThat(r.transferencia().referencia()).isEqualTo("DEVC260101");
                })
                .verifyComplete();
    }

    @Test
    void debeDevolverLaTransferenciaExistenteSinDuplicar_cuandoLaReferenciaSeRepite() {
        Mono<String> primeraYRepetida = cliente.transferir(transferencia("DEVC260102"))
                .map(r -> r.transferencia().idTransferencia())
                .flatMap(primera -> cliente.transferir(transferencia("DEVC260102"))
                        .map(r -> r.tipo() + ":" + (primera.equals(r.transferencia().idTransferencia()))));

        StepVerifier.create(primeraYRepetida).expectNext("CONFIRMADA:true").verifyComplete();

        assertThat(simulador.transferenciasRegistradas("DEVC260102")).isEqualTo(1);
    }

    @Test
    void debeQuedarInciertaYLuegoEncontrarUnaSola_cuandoPagosRedResponde504TrasRegistrarla() {
        SolicitudTransferencia solicitud = transferencia(REFERENCIA_504);
        AtomicReference<String> encontrada = new AtomicReference<>();

        StepVerifier.create(cliente.transferir(solicitud))
                .assertNext(r -> assertThat(r.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA))
                .verifyComplete();

        StepVerifier.create(cliente.buscarPorReferencia(solicitud.referencia()))
                .assertNext(t -> encontrada.set(t.idTransferencia()))
                .verifyComplete();
        StepVerifier.create(cliente.transferir(solicitud))
                .assertNext(r -> assertThat(r.transferencia().idTransferencia()).isEqualTo(encontrada.get()))
                .verifyComplete();
        assertThat(simulador.transferenciasRegistradas(solicitud.referencia())).isEqualTo(1);
    }

    @Test
    void debeCortarAlTimeoutDeLecturaYLuegoEncontrarlaPorReferencia_cuandoPagosRedTarda() {
        SolicitudTransferencia solicitud = transferencia(REFERENCIA_LENTA);
        long inicio = System.nanoTime();

        StepVerifier.create(cliente.transferir(solicitud))
                .assertNext(r -> assertThat(r.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA))
                .verifyComplete();

        assertThat(Duration.ofNanos(System.nanoTime() - inicio).toMillis()).isLessThan(2_000);
        StepVerifier.create(cliente.buscarPorReferencia(solicitud.referencia())).expectNextCount(1).verifyComplete();
    }

    @Test
    void debeDevolverVacio_cuandoLaReferenciaNoExiste() {
        String referencia = "DEVNOEXISTE";

        Mono<TransferenciaConfirmada> encontrada = cliente.buscarPorReferencia(referencia);

        StepVerifier.create(encontrada).verifyComplete();
    }

    @Test
    void debePedirUnSoloToken_cuandoSeHacenVariasTransferencias() {
        Flux<ResultadoTransferencia> transferencias = Flux.range(0, 12)
                .concatMap(i -> cliente.transferir(transferencia("DEVTOKEN" + i)));

        StepVerifier.create(transferencias).expectNextCount(12).verifyComplete();

        assertThat(simulador.solicitudesTokenUltimoMinuto()).isEqualTo(1);
    }

    @Test
    void debeResponder429ConRetryAfter_cuandoSePidenMasDeDiezTokensEnUnMinuto() {
        agotarTokens();

        var respuesta = pedirToken();

        respuesta.expectStatus().isEqualTo(429).expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "60");
    }

    @Test
    void debeQuedarInciertaSinReintentar_cuandoElTokenRecibe429() {
        agotarTokens();

        Mono<ResultadoTransferencia> resultado = cliente.transferir(transferencia("DEVC260103"));

        StepVerifier.create(resultado)
                .assertNext(r -> assertThat(r.tipo()).isEqualTo(ResultadoTransferencia.Tipo.INCIERTA))
                .verifyComplete();
        assertThat(simulador.transferenciasRegistradas("DEVC260103")).isZero();
    }

    @Test
    void debeResponder401_cuandoNoSeEnviaBearer() {
        SolicitudTransferencia solicitud = transferencia("DEVC260104");

        var respuesta = http.post().uri("/simulador/pagosred/v1/transferencias")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(TransferenciaRequest.de(solicitud)).exchange();

        respuesta.expectStatus().isUnauthorized();
    }

    @Test
    void debeQuedarRechazada_cuandoLaReferenciaPasaDeVeinteCaracteres() {
        SolicitudTransferencia solicitud = transferencia("DEV123456789012345678");

        Mono<ResultadoTransferencia> resultado = cliente.transferir(solicitud);

        StepVerifier.create(resultado)
                .assertNext(r -> assertThat(r.tipo()).isEqualTo(ResultadoTransferencia.Tipo.RECHAZADA))
                .verifyComplete();
    }

    private void agotarTokens() {
        for (int i = 0; i < 10; i++) {
            pedirToken().expectStatus().isOk();
        }
    }

    private WebTestClient.ResponseSpec pedirToken() {
        return http.post().uri("/simulador/pagosred/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", "client_credentials"))
                .exchange();
    }

    private String urlSimulador() {
        return "http://localhost:" + puerto + "/simulador/pagosred";
    }

    private static SolicitudTransferencia transferencia(String referencia) {
        return new SolicitudTransferencia(referencia,
                new SolicitudTransferencia.Beneficiario("CC", "1036625417", "Mariana Ospina Vélez"),
                new SolicitudTransferencia.Cuenta("Banco de Bogota", "ahorros", "48127730915"),
                1_000_000L, "Devolucion prima AU-310045");
    }
}
