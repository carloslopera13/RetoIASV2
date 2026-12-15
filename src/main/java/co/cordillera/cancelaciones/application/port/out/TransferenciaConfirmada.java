package co.cordillera.cancelaciones.application.port.out;

public record TransferenciaConfirmada(String idTransferencia, String referencia, String estado, long valor) {
}
