package co.cordillera.cancelaciones.application.port.out;

import co.cordillera.cancelaciones.domain.model.Vehiculo;
import reactor.core.publisher.Mono;

public interface VehiculoRepositoryPort {

    Mono<Vehiculo> buscarPorPlaca(String placa);
}
