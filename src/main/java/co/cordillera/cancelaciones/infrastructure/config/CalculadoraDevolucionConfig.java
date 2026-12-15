package co.cordillera.cancelaciones.infrastructure.config;

import co.cordillera.cancelaciones.domain.service.CalculadoraDevolucion;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CalculadoraDevolucionConfig {

    @Bean
    public CalculadoraDevolucion calculadoraDevolucion() {
        return new CalculadoraDevolucion();
    }
}
