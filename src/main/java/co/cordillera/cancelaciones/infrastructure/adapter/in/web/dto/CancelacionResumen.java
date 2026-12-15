package co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

public record CancelacionResumen(
        String id,
        String placa,
        String motivo,
        @JsonProperty("fecha_solicitud") LocalDate fechaSolicitud,
        @JsonProperty("fecha_efectiva") LocalDate fechaEfectiva,
        @JsonProperty("valor_devolucion") Long valorDevolucion,
        String estado) {

    public static CancelacionResumen de(CancelacionResumenVista vista) {
        return new CancelacionResumen(vista.id(), vista.placa(), vista.motivo(), vista.fechaSolicitud(),
                vista.fechaEfectiva(), vista.valorDevolucion(), vista.estado());
    }
}
