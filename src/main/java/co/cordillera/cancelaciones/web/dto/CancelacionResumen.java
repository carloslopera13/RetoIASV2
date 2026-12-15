package co.cordillera.cancelaciones.web.dto;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.dominio.EstadoCancelacion;
import co.cordillera.cancelaciones.dominio.Motivo;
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

    public CancelacionResumen(String id, String placa, Motivo motivo, LocalDate fechaSolicitud,
                              LocalDate fechaEfectiva, Long valorDevolucion, EstadoCancelacion estado) {
        this(id, placa, motivo.name(), fechaSolicitud, fechaEfectiva, valorDevolucion, estado.name());
    }

    public static CancelacionResumen de(Cancelacion c) {
        return new CancelacionResumen(c.getId(), c.getVehiculo().getPlaca(), c.getMotivo().name(),
                c.getFechaSolicitud(), c.getFechaEfectiva(), c.getValorDevolucion(), c.getEstado().name());
    }
}
