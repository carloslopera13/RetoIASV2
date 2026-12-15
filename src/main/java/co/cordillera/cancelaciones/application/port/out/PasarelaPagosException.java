package co.cordillera.cancelaciones.application.port.out;

public class PasarelaPagosException extends RuntimeException {

    private final String referencia;

    public PasarelaPagosException(String mensaje, String referencia, Throwable causa) {
        super(mensaje, causa);
        this.referencia = referencia;
    }

    public String getReferencia() {
        return referencia;
    }
}
