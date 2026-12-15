package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.DatosSensibles;

public record PagarDevolucionCommand(Beneficiario beneficiario, Cuenta cuenta) {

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
}
