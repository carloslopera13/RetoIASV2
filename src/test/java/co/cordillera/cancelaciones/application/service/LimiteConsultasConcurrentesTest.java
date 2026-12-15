package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class LimiteConsultasConcurrentesTest {

    @Test
    void debeEjecutarLaConsulta_cuandoHayPermisoDisponible() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(10));

        var resultado = limite.ejecutar(() -> "ok");

        assertThat(resultado).isEqualTo("ok");
    }

    @Test
    void debeLanzarConsultaSaturada_cuandoTodosLosPermisosEstanOcupados() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(10));

        var resultado = catchThrowable(() -> limite.ejecutar(() -> limite.ejecutar(() -> "segunda")));

        assertThat(resultado).isInstanceOf(ConsultaSaturadaException.class);
    }

    @Test
    void debeLiberarElPermiso_cuandoLaConsultaFalla() {
        var limite = new LimiteConsultasConcurrentes(1, Duration.ofMillis(10));
        catchThrowable(() -> limite.ejecutar(() -> {
            throw new IllegalStateException("falla de la consulta");
        }));

        var resultado = limite.ejecutar(() -> "despues del fallo");

        assertThat(resultado).isEqualTo("despues del fallo");
    }
}
