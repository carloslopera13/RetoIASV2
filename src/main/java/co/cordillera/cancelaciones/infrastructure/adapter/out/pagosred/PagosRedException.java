package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.PasarelaPagosException;

public class PagosRedException extends PasarelaPagosException {

    public PagosRedException(String mensaje, String referencia, Throwable causa) {
        super(mensaje, referencia, causa);
    }
}
