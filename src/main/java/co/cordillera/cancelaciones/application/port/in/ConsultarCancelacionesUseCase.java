package co.cordillera.cancelaciones.application.port.in;

import java.time.LocalDate;
import reactor.core.publisher.Flux;

public interface ConsultarCancelacionesUseCase {

    Flux<CancelacionResumenVista> porPoliza(String numeroPoliza, LocalDate desde, LocalDate hasta);
}
