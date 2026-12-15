package co.cordillera.cancelaciones.application.port.out;

public record ResultadoTransferencia(Tipo tipo, TransferenciaConfirmada transferencia) {

    public enum Tipo {
        /** PagosRed confirmó la transferencia (201, o 409 con la transferencia existente). */
        CONFIRMADA,
        /** No se sabe si PagosRed la registró (timeout, 504, 503, 429): no se reintenta en la petición. */
        INCIERTA,
        /** PagosRed la rechazó de forma definitiva (400, 401): puede reintentarse con la misma referencia. */
        RECHAZADA
    }

    public static ResultadoTransferencia confirmada(TransferenciaConfirmada transferencia) {
        return new ResultadoTransferencia(Tipo.CONFIRMADA, transferencia);
    }

    public static ResultadoTransferencia incierta() {
        return new ResultadoTransferencia(Tipo.INCIERTA, null);
    }

    public static ResultadoTransferencia rechazada() {
        return new ResultadoTransferencia(Tipo.RECHAZADA, null);
    }
}
