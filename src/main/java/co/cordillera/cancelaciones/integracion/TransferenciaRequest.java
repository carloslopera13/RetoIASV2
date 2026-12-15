package co.cordillera.cancelaciones.integracion;

import co.cordillera.cancelaciones.dominio.DatosSensibles;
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

        @Override
        public String toString() {
            return "Beneficiario[tipoDocumento=" + tipoDocumento + ", numeroDocumento="
                    + DatosSensibles.enmascarar(numeroDocumento) + "]";
        }
    }

    public record Cuenta(String banco, String tipo, String numero) {

        @Override
        public String toString() {
            return "Cuenta[banco=" + banco + ", tipo=" + tipo + ", numero=" + DatosSensibles.enmascarar(numero) + "]";
        }
    }

    @Override
    public String toString() {
        return "TransferenciaRequest[referencia=" + referencia + ", beneficiario=" + beneficiario
                + ", cuenta=" + cuenta + ", valor=" + valor + "]";
    }
}
