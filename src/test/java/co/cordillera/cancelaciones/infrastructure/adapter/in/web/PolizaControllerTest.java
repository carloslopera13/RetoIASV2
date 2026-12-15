package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;
import co.cordillera.cancelaciones.application.service.LimiteConsultasConcurrentes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import reactor.core.publisher.Flux;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureWebTestClient
class PolizaControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private LimiteConsultasConcurrentes limiteConsultas;

    @Test
    void debeResponder503ConMensajeGenerico_cuandoElLimiteDeConsultasEstaSaturado() {
        when(limiteConsultas.ejecutar(any())).thenReturn(Flux.error(new ConsultaSaturadaException()));

        var respuesta = webTestClient.get().uri("/polizas/FL-420388/cancelaciones").exchange();

        respuesta.expectStatus().isEqualTo(503)
                .expectHeader().valueEquals("Retry-After", "1")
                .expectBody()
                .jsonPath("$.error").isEqualTo("Servicio de consulta ocupado, intente de nuevo en unos segundos");
    }
}
