package co.cordillera.cancelaciones.web;

import co.cordillera.cancelaciones.servicio.CancelacionService;
import co.cordillera.cancelaciones.servicio.DevolucionService;
import co.cordillera.cancelaciones.web.dto.CancelacionRespuesta;
import co.cordillera.cancelaciones.web.dto.SolicitudCancelacion;
import co.cordillera.cancelaciones.web.dto.SolicitudDevolucion;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/cancelaciones")
public class CancelacionController {

    private final CancelacionService cancelacionService;
    private final DevolucionService devolucionService;

    public CancelacionController(CancelacionService cancelacionService, DevolucionService devolucionService) {
        this.cancelacionService = cancelacionService;
        this.devolucionService = devolucionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CancelacionRespuesta registrar(@Valid @RequestBody SolicitudCancelacion solicitud) {
        return CancelacionRespuesta.de(cancelacionService.registrar(solicitud));
    }

    @PostMapping("/{id}/devolucion")
    public CancelacionRespuesta pagar(@PathVariable String id, @Valid @RequestBody SolicitudDevolucion solicitud) {
        return CancelacionRespuesta.de(devolucionService.pagar(id, solicitud));
    }
}
