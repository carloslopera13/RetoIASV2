package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import reactor.core.publisher.Mono;

public interface PagarDevolucionUseCase {

    Mono<Cancelacion> pagar(String idCancelacion, PagarDevolucionCommand comando);
}
