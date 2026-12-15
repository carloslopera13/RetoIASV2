package co.cordillera.cancelaciones.application.port.out;

import co.cordillera.cancelaciones.domain.model.DatosSensibles;

public record SolicitudTransferencia(
        String referencia,
        Beneficiario beneficiario,
        Cuenta cuenta,
        long valor,
        String concepto) {

    public record Beneficiario(String tipoDocumento, String numeroDocumento, String nombre) {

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
        return "SolicitudTransferencia[referencia=" + referencia + ", beneficiario=" + beneficiario
                + ", cuenta=" + cuenta + ", valor=" + valor + "]";
    }
}
