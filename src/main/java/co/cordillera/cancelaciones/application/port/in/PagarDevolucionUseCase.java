package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.Cancelacion;

public interface PagarDevolucionUseCase {

    Cancelacion pagar(String idCancelacion, PagarDevolucionCommand comando);
}
