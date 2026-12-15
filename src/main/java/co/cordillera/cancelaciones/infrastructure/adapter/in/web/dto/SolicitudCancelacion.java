package co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto;

import co.cordillera.cancelaciones.application.port.in.RegistrarCancelacionCommand;
import co.cordillera.cancelaciones.domain.model.Motivo;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SolicitudCancelacion(
        @NotBlank @Size(max = 6) String placa,
        @NotNull Motivo motivo,
        @JsonProperty("fecha_efectiva") LocalDate fechaEfectiva) {

    public RegistrarCancelacionCommand aComando() {
        return new RegistrarCancelacionCommand(placa, motivo, fechaEfectiva);
    }
}
