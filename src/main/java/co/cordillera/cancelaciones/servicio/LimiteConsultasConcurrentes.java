package co.cordillera.cancelaciones.servicio;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class LimiteConsultasConcurrentes {

    private final Semaphore permisos;
    private final Duration esperaMaxima;

    public LimiteConsultasConcurrentes(
            @Value("${cancelaciones.consulta.max-concurrentes:5}") int maxConcurrentes,
            @Value("${cancelaciones.consulta.espera-maxima:1s}") Duration esperaMaxima) {
        this.permisos = new Semaphore(maxConcurrentes, true);
        this.esperaMaxima = esperaMaxima;
    }

    public <T> T ejecutar(Supplier<T> consulta) {
        if (!obtenerPermiso()) {
            throw new ConsultaSaturadaException();
        }
        try {
            return consulta.get();
        } finally {
            permisos.release();
        }
    }

    private boolean obtenerPermiso() {
        try {
            return permisos.tryAcquire(esperaMaxima.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
