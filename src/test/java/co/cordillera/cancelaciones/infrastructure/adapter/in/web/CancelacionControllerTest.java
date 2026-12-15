package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;


@SpringBootTest
@AutoConfigureWebTestClient
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CancelacionControllerTest {

    @TestConfiguration
    static class RelojFijo {
        @Bean
        @Primary
        Clock relojFijo() {
            ZoneId bogota = ZoneId.of("America/Bogota");
            return Clock.fixed(LocalDate.of(2026, 11, 27).atStartOfDay(bogota).toInstant(), bogota);
        }
    }

    @Autowired
    private WebTestClient webTestClient;

    private WebTestClient.ResponseSpec registrar(String cuerpo) {
        return webTestClient.post().uri("/cancelaciones").contentType(MediaType.APPLICATION_JSON).bodyValue(cuerpo).exchange();
    }

    @Test
    void registraUnaCancelacion_C26_0008() {
        String cuerpo = """
                {"placa": "TXB611", "motivo": "REVOCACION_ASEGURADORA"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.id").isEqualTo("C-26-0009")
                .jsonPath("$.fecha_efectiva").isEqualTo("2026-12-07")
                .jsonPath("$.valor_devolucion").isEqualTo(1_900_000)
                .jsonPath("$.estado").isEqualTo("CALCULADA")
                .jsonPath("$.placa").isEqualTo("TXB611");
    }

    @Test
    void rechazaConUnprocessableUnVehiculoYaCanceladoEnLaVigencia_C26_0007() {
        String cuerpo = """
                {"placa": "GQT418", "motivo": "SOLICITUD_TOMADOR"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isEqualTo(422);
    }

    @Test
    void rechazaConUnprocessableUnaFechaAnteriorALaSolicitud() {
        String cuerpo = """
                {"placa": "TXB611", "motivo": "SOLICITUD_TOMADOR", "fecha_efectiva": "2026-11-01"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isEqualTo(422);
    }

    @Test
    void rechazaConUnprocessableUnaPlacaInexistente() {
        String cuerpo = """
                {"placa": "ZZZ999", "motivo": "SOLICITUD_TOMADOR"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isEqualTo(422);
    }

    @Test
    void rechazaUnCuerpoInvalido() {
        String cuerpo = "{\"motivo\": \"SOLICITUD_TOMADOR\"}";

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isBadRequest();
    }

    @Test
    void rechazaUnMotivoDesconocido() {
        String cuerpo = "{\"placa\": \"TXB611\", \"motivo\": \"OTRO\"}";

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isBadRequest();
    }

    @Test
    void rechazaUnJsonMalFormado() {
        String cuerpo = "{\"placa\": ";

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isBadRequest();
    }

    @Test
    void rechazaUnaFechaMalFormada() {
        String cuerpo = "{\"placa\": \"TXB611\", \"motivo\": \"SOLICITUD_TOMADOR\", \"fecha_efectiva\": \"01/12/2026\"}";

        var respuesta = registrar(cuerpo);

        respuesta.expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.error").isEqualTo("Cuerpo o parámetros inválidos");
    }

    @Test
    void rechazaUnFiltroDeFechaMalFormado() {
        var peticion = webTestClient.get().uri("/polizas/AU-310045/cancelaciones" + "?desde=ayer");

        var respuesta = peticion.exchange();

        respuesta.expectStatus().isBadRequest();
    }

    @Test
    void consultaLasCancelacionesDeUnaPoliza() {
        var peticion = webTestClient.get().uri("/polizas/AU-310045/cancelaciones");

        var respuesta = peticion.exchange();

        respuesta.expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0].id").isEqualTo("C-26-0001");
    }
}
