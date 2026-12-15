package co.cordillera.cancelaciones.application.port.in;

import java.time.LocalDate;
import java.util.List;

public interface ConsultarCancelacionesUseCase {

    List<CancelacionResumenVista> porPoliza(String numeroPoliza, LocalDate desde, LocalDate hasta);
}
