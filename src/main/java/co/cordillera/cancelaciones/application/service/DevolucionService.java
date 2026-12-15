package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.domain.exception.NoEncontradoException;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import co.cordillera.cancelaciones.application.port.in.PagarDevolucionCommand;
import co.cordillera.cancelaciones.application.port.in.PagarDevolucionUseCase;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosException;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosPort;
import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Paga la devolución con como máximo una transferencia por cancelación.
 * La base de datos solo se usa en transacciones cortas; la llamada a PagosRed va fuera de ellas.
 */
@Service
public class DevolucionService implements PagarDevolucionUseCase {

    private static final Logger log = LoggerFactory.getLogger(DevolucionService.class);
    private static final Set<EstadoCancelacion> RESERVABLES = EnumSet.of(EstadoCancelacion.CALCULADA, EstadoCancelacion.FALLIDA);

    private final CancelacionRepositoryPort cancelacionRepository;
    private final PasarelaPagosPort pasarelaPagos;
    private final TransactionTemplate transaccion;

    public DevolucionService(CancelacionRepositoryPort cancelacionRepository, PasarelaPagosPort pasarelaPagos,
                             PlatformTransactionManager transactionManager) {
        this.cancelacionRepository = cancelacionRepository;
        this.pasarelaPagos = pasarelaPagos;
        this.transaccion = new TransactionTemplate(transactionManager);
    }

    @Override
    public Cancelacion pagar(String idCancelacion, PagarDevolucionCommand solicitud) {
        Reserva propia = transaccion.execute(estado -> reservar(idCancelacion, solicitud));
        Reserva reserva = propia != null ? propia : transaccion.execute(estado -> estadoActual(idCancelacion));
        Cancelacion cancelacion = reserva.cancelacion();
        if (cancelacion.getEstado() == EstadoCancelacion.PAGADA) {
            log.info("Devolución {} ya pagada: reenvío idempotente", idCancelacion);
            return cancelacion;
        }
        String referencia = cancelacion.getReferenciaPago();
        Optional<TransferenciaConfirmada> existente;
        try {
            existente = reserva.debeReconciliar() ? pasarelaPagos.buscarPorReferencia(referencia) : Optional.empty();
        } catch (PasarelaPagosException e) {
            log.warn("No fue posible reconciliar la devolución {} referencia={}: queda {}", idCancelacion, referencia,
                    cancelacion.getEstado());
            return cancelacion;
        }
        if (existente.isPresent()) {
            return registrarResultado(idCancelacion, ResultadoTransferencia.confirmada(existente.get()));
        }
        if (!reserva.propia() && !reserva.debeReconciliar()) {
            log.info("Devolución {} EN_PROCESO por otra petición, sin transferencia confirmada todavía", idCancelacion);
            return cancelacion;
        }
        SolicitudTransferencia transferencia = nuevaTransferencia(cancelacion, solicitud, referencia);
        log.info("Enviando devolución de la cancelación {} referencia={} valor={}", idCancelacion, referencia,
                transferencia.valor());
        return registrarResultado(idCancelacion, pasarelaPagos.transferir(transferencia));
    }

    static String referenciaDe(String idCancelacion) {
        return "DEV" + idCancelacion.replace("-", "");
    }

    private Reserva reservar(String idCancelacion, PagarDevolucionCommand solicitud) {
        Cancelacion cancelacion = buscar(idCancelacion);
        if (cancelacion.getEstado() == EstadoCancelacion.CERRADA) {
            throw new ReglaNegocioException("La cancelación está cerrada sin devolución");
        }
        validarBeneficiarioEsTomador(cancelacion, solicitud);
        EstadoCancelacion estadoPrevio = cancelacion.getEstado();
        String referencia = referenciaDe(idCancelacion);
        int reservadas = cancelacionRepository.reservarPago(idCancelacion, referencia, EstadoCancelacion.EN_PROCESO,
                RESERVABLES);
        if (reservadas == 1) {
            cancelacion.reservarPago(referencia);
            cancelacion.registrarBeneficiario(
                    solicitud.beneficiario().tipoDocumento(), solicitud.beneficiario().numeroDocumento(),
                    solicitud.beneficiario().nombre(), solicitud.cuenta().banco(), solicitud.cuenta().tipo(),
                    solicitud.cuenta().numero());
            return new Reserva(cancelacion, true, estadoPrevio == EstadoCancelacion.FALLIDA);
        }
        return null;
    }

    private Reserva estadoActual(String idCancelacion) {
        Cancelacion actual = buscar(idCancelacion);
        boolean sinConfirmar = actual.getEstado() == EstadoCancelacion.EN_PROCESO && actual.getIdTransferencia() == null;
        return new Reserva(actual, false, sinConfirmar);
    }

    private Cancelacion registrarResultado(String idCancelacion, ResultadoTransferencia resultado) {
        return transaccion.execute(estado -> {
            Cancelacion cancelacion = buscar(idCancelacion);
            switch (resultado.tipo()) {
                case CONFIRMADA -> {
                    cancelacion.marcarPagada(cancelacion.getReferenciaPago(), resultado.transferencia().idTransferencia());
                    log.info("Devolución {} registrada en PagosRed con id {}", idCancelacion,
                            resultado.transferencia().idTransferencia());
                }
                case RECHAZADA -> {
                    cancelacion.marcarFallida(cancelacion.getReferenciaPago());
                    log.warn("Devolución {} rechazada por PagosRed: queda FALLIDA", idCancelacion);
                }
                case INCIERTA -> log.warn("Devolución {} sin confirmación de PagosRed: queda EN_PROCESO", idCancelacion);
            }
            return cancelacion;
        });
    }

    private Cancelacion buscar(String idCancelacion) {
        return cancelacionRepository.buscarConPoliza(idCancelacion)
                .orElseThrow(() -> new NoEncontradoException("No existe la cancelación " + idCancelacion));
    }

    private void validarBeneficiarioEsTomador(Cancelacion cancelacion, PagarDevolucionCommand solicitud) {
        String documento = solicitud.beneficiario().tipoDocumento().trim() + " "
                + solicitud.beneficiario().numeroDocumento().trim();
        String tomador = cancelacion.getVehiculo().getPoliza().getTomadorDocumento();
        if (!documento.equalsIgnoreCase(tomador.trim())) {
            throw new ReglaNegocioException("El beneficiario debe ser el tomador de la póliza");
        }
    }

    private SolicitudTransferencia nuevaTransferencia(Cancelacion cancelacion, PagarDevolucionCommand solicitud,
                                                    String referencia) {
        return new SolicitudTransferencia(
                referencia,
                new SolicitudTransferencia.Beneficiario(solicitud.beneficiario().tipoDocumento(),
                        solicitud.beneficiario().numeroDocumento(), solicitud.beneficiario().nombre()),
                new SolicitudTransferencia.Cuenta(solicitud.cuenta().banco(), solicitud.cuenta().tipo(),
                        solicitud.cuenta().numero()),
                cancelacion.getValorDevolucion(),
                "Devolucion prima " + cancelacion.getVehiculo().getPoliza().getNumero());
    }

    private record Reserva(Cancelacion cancelacion, boolean propia, boolean debeReconciliar) {
    }
}
