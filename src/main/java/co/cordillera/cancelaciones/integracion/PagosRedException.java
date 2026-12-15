package co.cordillera.cancelaciones.integracion;

public class PagosRedException extends RuntimeException {

    private final String referencia;

    public PagosRedException(String mensaje, String referencia, Throwable causa) {
        super(mensaje, causa);
        this.referencia = referencia;
    }

    public String getReferencia() {
        return referencia;
    }
}
