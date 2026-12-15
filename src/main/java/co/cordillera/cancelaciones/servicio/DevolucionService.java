package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.dominio.EstadoCancelacion;
import co.cordillera.cancelaciones.integracion.PagosRedClient;
import co.cordillera.cancelaciones.integracion.PagosRedException;
import co.cordillera.cancelaciones.integracion.TransferenciaRequest;
import co.cordillera.cancelaciones.integracion.TransferenciaResponse;
import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.web.dto.SolicitudDevolucion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DevolucionService {

    private static final Logger log = LoggerFactory.getLogger(DevolucionService.class);

    private final CancelacionRepository cancelacionRepository;
    private final PagosRedClient pagosRedClient;

    public DevolucionService(CancelacionRepository cancelacionRepository, PagosRedClient pagosRedClient) {
        this.cancelacionRepository = cancelacionRepository;
        this.pagosRedClient = pagosRedClient;
    }

    @Transactional
    public Cancelacion pagar(String idCancelacion, SolicitudDevolucion solicitud) {
        Cancelacion cancelacion = cancelacionRepository.findById(idCancelacion)
                .orElseThrow(() -> new NoEncontradoException("No existe la cancelación " + idCancelacion));
        if (cancelacion.getEstado() == EstadoCancelacion.CERRADA) {
            throw new ReglaNegocioException("La cancelación está cerrada sin devolución");
        }

        cancelacion.registrarBeneficiario(
                solicitud.beneficiario().tipoDocumento(), solicitud.beneficiario().numeroDocumento(),
                solicitud.beneficiario().nombre(), solicitud.cuenta().banco(), solicitud.cuenta().tipo(),
                solicitud.cuenta().numero());

        TransferenciaRequest transferencia = new TransferenciaRequest(
                null,
                new TransferenciaRequest.Beneficiario(solicitud.beneficiario().tipoDocumento(),
                        solicitud.beneficiario().numeroDocumento(), solicitud.beneficiario().nombre()),
                new TransferenciaRequest.Cuenta(solicitud.cuenta().banco(), solicitud.cuenta().tipo(),
                        solicitud.cuenta().numero()),
                cancelacion.getValorDevolucion(),
                "Devolucion prima " + cancelacion.getVehiculo().getPoliza().getNumero());

        log.info("Enviando devolución de la cancelación {}: {}", idCancelacion, transferencia);
        try {
            TransferenciaResponse respuesta = pagosRedClient.transferir(transferencia);
            cancelacion.marcarPagada(respuesta.referencia(), respuesta.idTransferencia());
            log.info("Devolución {} registrada en PagosRed con id {}", idCancelacion, respuesta.idTransferencia());
        } catch (PagosRedException e) {
            log.error("No fue posible pagar la devolución {}", idCancelacion, e);
            cancelacion.marcarFallida(e.getReferencia());
        }
        return cancelacion;
    }
}
