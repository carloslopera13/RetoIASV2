package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

class LimiteConsultasConcurrentesTest {

    @Test
    void debeEjecutarLaConsulta_cuandoHayPermisoDisponible() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(40));

        var resultado = limite.ejecutar(() -> Flux.just("ok"));

        StepVerifier.create(resultado).expectNext("ok").verifyComplete();
    }

    @Test
    void debeEmitirConsultaSaturada_cuandoTodosLosPermisosSiguenOcupadosTrasLaEspera() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(40));

        var resultado = limite.ejecutar(() -> limite.ejecutar(() -> Flux.just("segunda")));

        StepVerifier.create(resultado).expectError(ConsultaSaturadaException.class).verify(Duration.ofSeconds(2));
    }

    @Test
    void debeEsperarElPermiso_cuandoSeLiberaAntesDelLimiteDeEspera() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofSeconds(1));
        var ocupada = limite.ejecutar(() -> Flux.just("primera").delayElements(Duration.ofMillis(100)));

        var resultado = Flux.merge(ocupada, limite.ejecutar(() -> Flux.just("segunda")));

        StepVerifier.create(resultado).expectNext("primera", "segunda").verifyComplete();
    }

    @Test
    void debeLiberarElPermiso_cuandoLaConsultaFalla() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(40));
        StepVerifier.create(limite.ejecutar(() -> Flux.<String>error(new IllegalStateException("falla"))))
                .expectError(IllegalStateException.class).verify();

        var resultado = limite.ejecutar(() -> Flux.just("despues del fallo"));

        StepVerifier.create(resultado).expectNext("despues del fallo").verifyComplete();
    }

    @Test
    void noDebeEjecutarLaConsulta_cuandoNadieSeSuscribe() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(40));
        var llamadas = new AtomicInteger();

        limite.ejecutar(() -> {
            llamadas.incrementAndGet();
            return Flux.just("x");
        });

        StepVerifier.create(limite.ejecutar(() -> Flux.just(llamadas.get()))).expectNext(0).verifyComplete();
    }
}
