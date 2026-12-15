package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.application.port.in.PagarDevolucionUseCase;
import co.cordillera.cancelaciones.application.port.in.RegistrarCancelacionUseCase;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.CancelacionRespuesta;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.SolicitudCancelacion;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.SolicitudDevolucion;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.regex.Pattern;

@RestController
@RequestMapping("/cancelaciones")
public class CancelacionController {

    static final String CLAVE_MDC_REQUEST_ID = "requestId";
    private static final Pattern REQUEST_ID_VALIDO = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private final RegistrarCancelacionUseCase registrarCancelacion;
    private final PagarDevolucionUseCase pagarDevolucion;

    public CancelacionController(RegistrarCancelacionUseCase registrarCancelacion, PagarDevolucionUseCase pagarDevolucion) {
        this.registrarCancelacion = registrarCancelacion;
        this.pagarDevolucion = pagarDevolucion;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CancelacionRespuesta registrar(@Valid @RequestBody SolicitudCancelacion solicitud) {
        return CancelacionRespuesta.de(registrarCancelacion.registrar(solicitud.aComando()));
    }

    @PostMapping("/{id}/devolucion")
    public CancelacionRespuesta pagar(@PathVariable String id, @Valid @RequestBody SolicitudDevolucion solicitud,
                                      @RequestHeader(value = "X-Request-Id", required = false) String requestId) {
        if (requestId != null && REQUEST_ID_VALIDO.matcher(requestId).matches()) {
            MDC.put(CLAVE_MDC_REQUEST_ID, requestId);
        }
        try {
            return CancelacionRespuesta.de(pagarDevolucion.pagar(id, solicitud.aComando()));
        } finally {
            MDC.remove(CLAVE_MDC_REQUEST_ID);
        }
    }
}
