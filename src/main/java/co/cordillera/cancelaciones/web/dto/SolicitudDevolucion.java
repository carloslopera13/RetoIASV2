package co.cordillera.cancelaciones.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SolicitudDevolucion(
        @NotNull @Valid Beneficiario beneficiario,
        @NotNull @Valid Cuenta cuenta) {

    public record Beneficiario(
            @NotBlank @JsonProperty("tipo_documento") String tipoDocumento,
            @NotBlank @JsonProperty("numero_documento") String numeroDocumento,
            @NotBlank String nombre) {
    }

    public record Cuenta(
            @NotBlank String banco,
            @NotBlank String tipo,
            @NotBlank String numero) {
    }
}
