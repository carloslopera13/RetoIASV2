package co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.DatosSensibles;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CancelacionRespuesta(
        String id,
        String placa,
        @JsonProperty("poliza") String poliza,
        String motivo,
        @JsonProperty("fecha_solicitud") LocalDate fechaSolicitud,
        @JsonProperty("fecha_efectiva") LocalDate fechaEfectiva,
        @JsonProperty("valor_devolucion") Long valorDevolucion,
        String estado,
        @JsonProperty("beneficiario_documento") String beneficiarioDocumento,
        @JsonProperty("cuenta_numero") String cuentaNumero,
        @JsonProperty("referencia_pago") String referenciaPago,
        @JsonProperty("id_transferencia") String idTransferencia) {

    public static CancelacionRespuesta de(Cancelacion c) {
        return new CancelacionRespuesta(c.getId(), c.getVehiculo().getPlaca(),
                c.getVehiculo().getPoliza().getNumero(), c.getMotivo().name(), c.getFechaSolicitud(),
                c.getFechaEfectiva(), c.getValorDevolucion(), c.getEstado().name(),
                DatosSensibles.enmascarar(c.getBeneficiarioDocumento()), DatosSensibles.enmascarar(c.getCuentaNumero()),
                c.getReferenciaPago(), c.getIdTransferencia());
    }
}
