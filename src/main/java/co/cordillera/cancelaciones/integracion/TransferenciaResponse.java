package co.cordillera.cancelaciones.integracion;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TransferenciaResponse(
        @JsonProperty("id_transferencia") String idTransferencia,
        String referencia,
        String estado,
        long valor) {
}
