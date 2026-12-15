package co.cordillera.cancelaciones.web.dto;

import co.cordillera.cancelaciones.dominio.Motivo;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SolicitudCancelacion(
        @NotBlank @Size(max = 6) String placa,
        @NotNull Motivo motivo,
        @JsonProperty("fecha_efectiva") LocalDate fechaEfectiva) {
}
