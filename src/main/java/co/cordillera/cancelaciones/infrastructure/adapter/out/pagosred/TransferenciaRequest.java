package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.domain.model.DatosSensibles;
import com.fasterxml.jackson.annotation.JsonProperty;

public record TransferenciaRequest(
        String referencia,
        Beneficiario beneficiario,
        Cuenta cuenta,
        long valor,
        String concepto) {

    static TransferenciaRequest de(SolicitudTransferencia s) {
        return new TransferenciaRequest(s.referencia(),
                new Beneficiario(s.beneficiario().tipoDocumento(), s.beneficiario().numeroDocumento(),
                        s.beneficiario().nombre()),
                new Cuenta(s.cuenta().banco(), s.cuenta().tipo(), s.cuenta().numero()),
                s.valor(), s.concepto());
    }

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
