package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.infrastructure.simulador.PagosRedSimuladorController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Flujo completo de la devolución contra el simulador: referencia determinista, reenvío idempotente,
 * respuesta enmascarada y datos cifrados en la base.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=18080", "pagosred.base-url=http://localhost:18080/simulador/pagosred"})
@DirtiesContext
class DevolucionFlujoTest {

    private static final String CUERPO_DEVOLUCION = """
            {"beneficiario": {"tipo_documento": "NIT", "numero_documento": "890912773",
                              "nombre": "Distribuidora Antioqueña de Alimentos S.A."},
             "cuenta": {"banco": "Banco de Bogota", "tipo": "corriente", "numero": "48127730915"}}
            """;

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
    private TestRestTemplate http;

    @Autowired
    private DatabaseClient db;

    @Autowired
    private PagosRedSimuladorController simulador;

    @Test
    void debeCrearUnaSolaTransferenciaYProtegerLosDatos_cuandoElPortalReenviaLaDevolucion() {
        simulador.reiniciar();
        String id = (String) http.postForEntity("/cancelaciones",
                json("{\"placa\": \"TXB611\", \"motivo\": \"REVOCACION_ASEGURADORA\"}"), Map.class).getBody().get("id");

        ResponseEntity<String> primera = http.postForEntity("/cancelaciones/" + id + "/devolucion", json(CUERPO_DEVOLUCION), String.class);
        ResponseEntity<String> reenvio = http.postForEntity("/cancelaciones/" + id + "/devolucion", json(CUERPO_DEVOLUCION), String.class);

        String referencia = "DEV" + id.replace("-", "");
        assertThat(primera.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reenvio.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(primera.getBody()).contains("\"estado\":\"PAGADA\"", referencia, "****2773", "****0915")
                .doesNotContain("890912773").doesNotContain("48127730915");
        assertThat(reenvio.getBody()).isEqualTo(primera.getBody());
        assertThat(simulador.transferenciasRegistradas(referencia)).isEqualTo(1);
        StepVerifier.create(db.sql("SELECT beneficiario_documento, cuenta_numero FROM cancelacion WHERE id = :id")
                        .bind("id", id).fetch().one())
                .assertNext(fila -> assertThat(fila.values()).allSatisfy(valor -> assertThat((String) valor)
                        .doesNotContain("890912773").doesNotContain("48127730915").isNotBlank()))
                .verifyComplete();
    }

    @Test
    void debeResponder422_cuandoElBeneficiarioNoEsElTomador() {
        String id = (String) http.postForEntity("/cancelaciones",
                json("{\"placa\": \"TXB150\", \"motivo\": \"REVOCACION_ASEGURADORA\"}"), Map.class).getBody().get("id");

        ResponseEntity<String> respuesta = http.postForEntity("/cancelaciones/" + id + "/devolucion",
                json(CUERPO_DEVOLUCION.replace("890912773", "800123456")), String.class);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void debeResponder400_cuandoElNumeroDeCuentaSuperaLaLongitudMaxima() {
        String cuerpo = CUERPO_DEVOLUCION.replace("48127730915", "481277309154812773091");

        ResponseEntity<String> respuesta = http.postForEntity("/cancelaciones/C-26-0001/devolucion", json(cuerpo),
                String.class);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private static HttpEntity<String> json(String cuerpo) {
        HttpHeaders cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        cabeceras.set("X-Request-Id", "b81e");
        return new HttpEntity<>(cuerpo, cabeceras);
    }
}
