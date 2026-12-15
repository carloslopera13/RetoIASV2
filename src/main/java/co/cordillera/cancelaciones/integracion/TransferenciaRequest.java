package co.cordillera.cancelaciones.integracion;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TransferenciaRequest(
        String referencia,
        Beneficiario beneficiario,
        Cuenta cuenta,
        long valor,
        String concepto) {

    public record Beneficiario(
            @JsonProperty("tipo_documento") String tipoDocumento,
            @JsonProperty("numero_documento") String numeroDocumento,
            String nombre) {
    }

    public record Cuenta(String banco, String tipo, String numero) {
    }

    public TransferenciaRequest conReferencia(String nuevaReferencia) {
        return new TransferenciaRequest(nuevaReferencia, beneficiario, cuenta, valor, concepto);
    }
}
