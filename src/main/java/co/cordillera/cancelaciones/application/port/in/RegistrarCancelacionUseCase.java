package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.Cancelacion;

public interface RegistrarCancelacionUseCase {

    Cancelacion registrar(RegistrarCancelacionCommand comando);
}
