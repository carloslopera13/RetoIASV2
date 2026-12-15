package co.cordillera.cancelaciones.servicio;

public class ConsultaSaturadaException extends RuntimeException {
    public ConsultaSaturadaException() {
        super("Servicio de consulta ocupado, intente de nuevo en unos segundos");
    }
}
