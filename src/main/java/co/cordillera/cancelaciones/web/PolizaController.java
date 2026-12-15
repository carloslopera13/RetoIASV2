package co.cordillera.cancelaciones.web;

import co.cordillera.cancelaciones.servicio.ConsultaCancelacionesService;
import co.cordillera.cancelaciones.servicio.LimiteConsultasConcurrentes;
import co.cordillera.cancelaciones.web.dto.CancelacionResumen;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/polizas")
public class PolizaController {

    private final ConsultaCancelacionesService consultaService;

    private final LimiteConsultasConcurrentes limiteConsultas;

    public PolizaController(ConsultaCancelacionesService consultaService,
                            LimiteConsultasConcurrentes limiteConsultas) {
        this.consultaService = consultaService;
        this.limiteConsultas = limiteConsultas;
    }

    @GetMapping("/{numero}/cancelaciones")
    public List<CancelacionResumen> cancelaciones(
            @PathVariable String numero,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return limiteConsultas.ejecutar(() -> consultaService.porPoliza(numero, desde, hasta));
    }
}
