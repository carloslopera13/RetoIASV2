package co.cordillera.cancelaciones.application.port.out;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.Collection;

public interface CancelacionRepositoryPort {

    Mono<Long> siguienteConsecutivo();

    Mono<Boolean> existsByVehiculoPlacaAndFechaEfectivaBetween(String placa, LocalDate desde, LocalDate hasta);

    Mono<Cancelacion> buscarConPoliza(String id);

    Mono<Integer> reservarPago(String id, String referencia, EstadoCancelacion nuevo, Collection<EstadoCancelacion> reservables);

    Flux<CancelacionResumenVista> resumenPorPoliza(String numero, LocalDate desde, LocalDate hasta);

    Mono<Cancelacion> guardar(Cancelacion cancelacion);

    Mono<Cancelacion> actualizar(Cancelacion cancelacion);
}
