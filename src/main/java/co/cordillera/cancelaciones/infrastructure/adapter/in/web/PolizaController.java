package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.application.port.in.ConsultarCancelacionesUseCase;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.CancelacionResumen;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/polizas")
public class PolizaController {

    private final ConsultarCancelacionesUseCase consultarCancelaciones;

    public PolizaController(ConsultarCancelacionesUseCase consultarCancelaciones) {
        this.consultarCancelaciones = consultarCancelaciones;
    }

    @GetMapping("/{numero}/cancelaciones")
    public Mono<List<CancelacionResumen>> cancelaciones(
            @PathVariable String numero,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return consultarCancelaciones.porPoliza(numero, desde, hasta).map(CancelacionResumen::de).collectList();
    }
}
