package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;
import co.cordillera.cancelaciones.application.service.LimiteConsultasConcurrentes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PolizaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LimiteConsultasConcurrentes limiteConsultas;

    @Test
    void debeResponder503ConMensajeGenerico_cuandoElLimiteDeConsultasEstaSaturado() throws Exception {
        when(limiteConsultas.ejecutar(any())).thenThrow(new ConsultaSaturadaException());

        var respuesta = mockMvc.perform(get("/polizas/FL-420388/cancelaciones"));

        respuesta.andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.error").value("Servicio de consulta ocupado, intente de nuevo en unos segundos"));
    }
}
