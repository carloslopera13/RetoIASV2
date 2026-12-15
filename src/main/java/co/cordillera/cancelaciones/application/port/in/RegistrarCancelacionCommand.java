package co.cordillera.cancelaciones.application.port.in;

import co.cordillera.cancelaciones.domain.model.Motivo;

import java.time.LocalDate;

public record RegistrarCancelacionCommand(String placa, Motivo motivo, LocalDate fechaEfectiva) {
}
