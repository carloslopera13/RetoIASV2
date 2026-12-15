package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import reactor.core.publisher.Mono;

public interface RegistrarCancelacionUseCase {

    Mono<Cancelacion> registrar(RegistrarCancelacionCommand comando);
}
