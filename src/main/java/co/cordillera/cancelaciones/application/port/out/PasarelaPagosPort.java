package co.cordillera.cancelaciones.application.port.out;

import reactor.core.publisher.Mono;

public interface PasarelaPagosPort {

    Mono<ResultadoTransferencia> transferir(SolicitudTransferencia solicitud);

    Mono<TransferenciaConfirmada> buscarPorReferencia(String referencia);
}
