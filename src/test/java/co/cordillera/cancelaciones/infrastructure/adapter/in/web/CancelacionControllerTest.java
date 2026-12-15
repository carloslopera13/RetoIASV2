package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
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
    private MockMvc mockMvc;

    private org.springframework.test.web.servlet.ResultActions registrar(String cuerpo) throws Exception {
        return mockMvc.perform(post("/cancelaciones").contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    @Test
    void registraUnaCancelacion_C26_0008() throws Exception {
        String cuerpo = """
                {"placa": "TXB611", "motivo": "REVOCACION_ASEGURADORA"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("C-26-0009"))
                .andExpect(jsonPath("$.fecha_efectiva").value("2026-12-07"))
                .andExpect(jsonPath("$.valor_devolucion").value(1_900_000))
                .andExpect(jsonPath("$.estado").value("CALCULADA"))
                .andExpect(jsonPath("$.placa").value("TXB611"));
    }

    @Test
    void rechazaConUnprocessableUnVehiculoYaCanceladoEnLaVigencia_C26_0007() throws Exception {
        String cuerpo = """
                {"placa": "GQT418", "motivo": "SOLICITUD_TOMADOR"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rechazaConUnprocessableUnaFechaAnteriorALaSolicitud() throws Exception {
        String cuerpo = """
                {"placa": "TXB611", "motivo": "SOLICITUD_TOMADOR", "fecha_efectiva": "2026-11-01"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rechazaConUnprocessableUnaPlacaInexistente() throws Exception {
        String cuerpo = """
                {"placa": "ZZZ999", "motivo": "SOLICITUD_TOMADOR"}
                """;

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rechazaUnCuerpoInvalido() throws Exception {
        String cuerpo = "{\"motivo\": \"SOLICITUD_TOMADOR\"}";

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isBadRequest());
    }

    @Test
    void rechazaUnMotivoDesconocido() throws Exception {
        String cuerpo = "{\"placa\": \"TXB611\", \"motivo\": \"OTRO\"}";

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isBadRequest());
    }

    @Test
    void rechazaUnJsonMalFormado() throws Exception {
        String cuerpo = "{\"placa\": ";

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isBadRequest());
    }

    @Test
    void rechazaUnaFechaMalFormada() throws Exception {
        String cuerpo = "{\"placa\": \"TXB611\", \"motivo\": \"SOLICITUD_TOMADOR\", \"fecha_efectiva\": \"01/12/2026\"}";

        var respuesta = registrar(cuerpo);

        respuesta.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Cuerpo o parámetros inválidos"));
    }

    @Test
    void rechazaUnFiltroDeFechaMalFormado() throws Exception {
        var peticion = get("/polizas/AU-310045/cancelaciones").param("desde", "ayer");

        var respuesta = mockMvc.perform(peticion);

        respuesta.andExpect(status().isBadRequest());
    }

    @Test
    void consultaLasCancelacionesDeUnaPoliza() throws Exception {
        var peticion = get("/polizas/AU-310045/cancelaciones");

        var respuesta = mockMvc.perform(peticion);

        respuesta.andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("C-26-0001"));
    }
}
