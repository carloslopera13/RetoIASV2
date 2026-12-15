package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.PagarDevolucionCommand;
import co.cordillera.cancelaciones.application.port.in.PagarDevolucionUseCase;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosException;
import co.cordillera.cancelaciones.application.port.out.PasarelaPagosPort;
import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.domain.exception.NoEncontradoException;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

import java.util.EnumSet;
import java.util.Set;

@Service
public class DevolucionService implements PagarDevolucionUseCase {

    private static final Logger log = LoggerFactory.getLogger(DevolucionService.class);
    private static final Set<EstadoCancelacion> RESERVABLES = EnumSet.of(EstadoCancelacion.CALCULADA, EstadoCancelacion.FALLIDA);

    private final CancelacionRepositoryPort cancelacionRepository;
    private final PasarelaPagosPort pasarelaPagos;
    private final TransactionalOperator transaccion;

    public DevolucionService(CancelacionRepositoryPort cancelacionRepository, PasarelaPagosPort pasarelaPagos,
                             TransactionalOperator transaccion) {
        this.cancelacionRepository = cancelacionRepository;
        this.pasarelaPagos = pasarelaPagos;
        this.transaccion = transaccion;
    }

    @Override
    public Mono<Cancelacion> pagar(String idCancelacion, PagarDevolucionCommand solicitud) {
        return transaccion.transactional(reservar(idCancelacion, solicitud))
                .switchIfEmpty(Mono.defer(() -> transaccion.transactional(estadoActual(idCancelacion))))
                .flatMap(reserva -> continuar(idCancelacion, solicitud, reserva));
    }

    static String referenciaDe(String idCancelacion) {
        return "DEV" + idCancelacion.replace("-", "");
    }

    private Mono<Cancelacion> continuar(String idCancelacion, PagarDevolucionCommand solicitud, Reserva reserva) {
        Cancelacion cancelacion = reserva.cancelacion();
        if (cancelacion.getEstado() == EstadoCancelacion.PAGADA) {
            log.info("Devolución {} ya pagada: reenvío idempotente", idCancelacion);
            return Mono.just(cancelacion);
        }
        String referencia = cancelacion.getReferenciaPago();
        Mono<ResultadoTransferencia> existente = reserva.debeReconciliar()
                ? pasarelaPagos.buscarPorReferencia(referencia).map(ResultadoTransferencia::confirmada)
                : Mono.empty();
        return existente
                .flatMap(confirmada -> registrarResultado(idCancelacion, confirmada))
                .switchIfEmpty(Mono.defer(() -> transferirSiCorresponde(idCancelacion, solicitud, reserva)))
                .onErrorResume(PasarelaPagosException.class, e -> {
                    log.warn("No fue posible reconciliar la devolución {} referencia={}: queda {}", idCancelacion,
                            referencia, cancelacion.getEstado());
                    return Mono.just(cancelacion);
                });
    }

    private Mono<Cancelacion> transferirSiCorresponde(String idCancelacion, PagarDevolucionCommand solicitud,
                                                      Reserva reserva) {
        Cancelacion cancelacion = reserva.cancelacion();
        if (!reserva.propia() && !reserva.debeReconciliar()) {
            log.info("Devolución {} EN_PROCESO por otra petición, sin transferencia confirmada todavía", idCancelacion);
            return Mono.just(cancelacion);
        }
        SolicitudTransferencia transferencia = nuevaTransferencia(cancelacion, solicitud, cancelacion.getReferenciaPago());
        log.info("Enviando devolución de la cancelación {} referencia={} valor={}", idCancelacion,
                transferencia.referencia(), transferencia.valor());
        return pasarelaPagos.transferir(transferencia)
                .flatMap(resultado -> registrarResultado(idCancelacion, resultado));
    }

    private Mono<Reserva> reservar(String idCancelacion, PagarDevolucionCommand solicitud) {
        return buscar(idCancelacion).flatMap(cancelacion -> {
            if (cancelacion.getEstado() == EstadoCancelacion.CERRADA) {
                return Mono.error(new ReglaNegocioException("La cancelación está cerrada sin devolución"));
            }
            validarBeneficiarioEsTomador(cancelacion, solicitud);
            EstadoCancelacion estadoPrevio = cancelacion.getEstado();
            String referencia = referenciaDe(idCancelacion);
            return cancelacionRepository.reservarPago(idCancelacion, referencia, EstadoCancelacion.EN_PROCESO, RESERVABLES)
                    .filter(reservadas -> reservadas == 1)
                    .flatMap(reservadas -> {
                        cancelacion.reservarPago(referencia);
                        cancelacion.registrarBeneficiario(
                                solicitud.beneficiario().tipoDocumento(), solicitud.beneficiario().numeroDocumento(),
                                solicitud.beneficiario().nombre(), solicitud.cuenta().banco(), solicitud.cuenta().tipo(),
                                solicitud.cuenta().numero());
                        return cancelacionRepository.actualizar(cancelacion)
                                .thenReturn(new Reserva(cancelacion, true, estadoPrevio == EstadoCancelacion.FALLIDA));
                    });
        });
    }

    private Mono<Reserva> estadoActual(String idCancelacion) {
        return buscar(idCancelacion).map(actual -> new Reserva(actual, false,
                actual.getEstado() == EstadoCancelacion.EN_PROCESO && actual.getIdTransferencia() == null));
    }

    private Mono<Cancelacion> registrarResultado(String idCancelacion, ResultadoTransferencia resultado) {
        return transaccion.transactional(buscar(idCancelacion).flatMap(cancelacion -> switch (resultado.tipo()) {
            case CONFIRMADA -> {
                cancelacion.marcarPagada(cancelacion.getReferenciaPago(), resultado.transferencia().idTransferencia());
                log.info("Devolución {} registrada en PagosRed con id {}", idCancelacion,
                        resultado.transferencia().idTransferencia());
                yield cancelacionRepository.actualizar(cancelacion);
            }
            case RECHAZADA -> {
                cancelacion.marcarFallida(cancelacion.getReferenciaPago());
                log.warn("Devolución {} rechazada por PagosRed: queda FALLIDA", idCancelacion);
                yield cancelacionRepository.actualizar(cancelacion);
            }
            case INCIERTA -> {
                log.warn("Devolución {} sin confirmación de PagosRed: queda EN_PROCESO", idCancelacion);
                yield Mono.just(cancelacion);
            }
        }));
    }

    private Mono<Cancelacion> buscar(String idCancelacion) {
        return cancelacionRepository.buscarConPoliza(idCancelacion)
                .switchIfEmpty(Mono.error(() -> new NoEncontradoException("No existe la cancelación " + idCancelacion)));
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
