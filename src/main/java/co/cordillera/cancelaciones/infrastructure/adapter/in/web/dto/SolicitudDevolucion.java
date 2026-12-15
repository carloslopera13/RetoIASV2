package co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto;

import co.cordillera.cancelaciones.application.port.in.PagarDevolucionCommand;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SolicitudDevolucion(
        @NotNull @Valid Beneficiario beneficiario,
        @NotNull @Valid Cuenta cuenta) {

    public PagarDevolucionCommand aComando() {
        return new PagarDevolucionCommand(
                new PagarDevolucionCommand.Beneficiario(beneficiario.tipoDocumento(), beneficiario.numeroDocumento(),
                        beneficiario.nombre()),
                new PagarDevolucionCommand.Cuenta(cuenta.banco(), cuenta.tipo(), cuenta.numero()));
    }

    public record Beneficiario(
            @NotBlank @Size(max = 3) @JsonProperty("tipo_documento") String tipoDocumento,
            @NotBlank @Size(max = 20) @JsonProperty("numero_documento") String numeroDocumento,
            @NotBlank @Size(max = 255) String nombre) {
    }

    public record Cuenta(
            @NotBlank @Size(max = 40) String banco,
            @NotBlank @Size(max = 10) String tipo,
            @NotBlank @Size(max = 20) String numero) {
    }
}
