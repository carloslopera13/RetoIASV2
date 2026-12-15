package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

@Component
public class LimiteConsultasConcurrentes {

    private static final Duration INTERVALO_REINTENTO = Duration.ofMillis(20);

    private final Semaphore permisos;
    private final long reintentos;

    public LimiteConsultasConcurrentes(
            @Value("${cancelaciones.consulta.max-concurrentes:5}") int maxConcurrentes,
            @Value("${cancelaciones.consulta.espera-maxima:1s}") Duration esperaMaxima) {
        this.permisos = new Semaphore(maxConcurrentes);
        this.reintentos = esperaMaxima.toMillis() / INTERVALO_REINTENTO.toMillis();
    }

    public <T> Flux<T> ejecutar(Supplier<Flux<T>> consulta) {
        return Flux.defer(() -> permisos.tryAcquire()
                        ? consulta.get().doFinally(senal -> permisos.release())
                        : Flux.<T>error(new ConsultaSaturadaException()))
                .retryWhen(Retry.fixedDelay(reintentos, INTERVALO_REINTENTO)
                        .filter(ConsultaSaturadaException.class::isInstance)
                        .onRetryExhaustedThrow((especificacion, senal) -> senal.failure()));
    }
}
