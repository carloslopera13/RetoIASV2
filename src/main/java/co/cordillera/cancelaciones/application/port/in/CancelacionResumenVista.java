package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.domain.model.Motivo;

import java.time.LocalDate;

public record CancelacionResumenVista(
        String id,
        String placa,
        String motivo,
        LocalDate fechaSolicitud,
        LocalDate fechaEfectiva,
        Long valorDevolucion,
        String estado) {

    public CancelacionResumenVista(String id, String placa, Motivo motivo, LocalDate fechaSolicitud,
                                   LocalDate fechaEfectiva, Long valorDevolucion, EstadoCancelacion estado) {
        this(id, placa, motivo.name(), fechaSolicitud, fechaEfectiva, valorDevolucion, estado.name());
    }
}
