package co.cordillera.cancelaciones.web.dto;

import co.cordillera.cancelaciones.dominio.Cancelacion;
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

    public static CancelacionResumen de(Cancelacion c) {
        return new CancelacionResumen(c.getId(), c.getVehiculo().getPlaca(), c.getMotivo().name(),
                c.getFechaSolicitud(), c.getFechaEfectiva(), c.getValorDevolucion(), c.getEstado().name());
    }
}
