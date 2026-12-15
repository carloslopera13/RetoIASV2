package co.cordillera.cancelaciones.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CancelacionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void registraUnaCancelacion() throws Exception {
        mockMvc.perform(post("/cancelaciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"placa": "TXB611", "motivo": "SOLICITUD_TOMADOR", "fecha_efectiva": "2027-03-01"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("CALCULADA"))
                .andExpect(jsonPath("$.placa").value("TXB611"));
    }

    @Test
    void rechazaUnCuerpoInvalido() throws Exception {
        mockMvc.perform(post("/cancelaciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\": \"SOLICITUD_TOMADOR\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void consultaLasCancelacionesDeUnaPoliza() throws Exception {
        mockMvc.perform(get("/polizas/AU-310045/cancelaciones"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("C-26-0001"));
    }
}
