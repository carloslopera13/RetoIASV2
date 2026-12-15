package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;
import com.fasterxml.jackson.annotation.JsonProperty;

public record TransferenciaResponse(
        @JsonProperty("id_transferencia") String idTransferencia,
        String referencia,
        String estado,
        long valor) {

    TransferenciaConfirmada aConfirmada() {
        return new TransferenciaConfirmada(idTransferencia, referencia, estado, valor);
    }
}
