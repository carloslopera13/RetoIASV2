package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.Motivo;
import co.cordillera.cancelaciones.domain.model.Poliza;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.application.port.out.VehiculoRepositoryPort;
import co.cordillera.cancelaciones.application.port.in.RegistrarCancelacionCommand;
import co.cordillera.cancelaciones.application.port.in.RegistrarCancelacionUseCase;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import co.cordillera.cancelaciones.domain.service.CalculadoraDevolucion;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

@Service
public class CancelacionService implements RegistrarCancelacionUseCase {

    private static final int DIAS_PREAVISO_REVOCACION = 10;

    private final VehiculoRepositoryPort vehiculoRepository;
    private final CancelacionRepositoryPort cancelacionRepository;
    private final CalculadoraDevolucion calculadora;
    private final Clock reloj;

    public CancelacionService(VehiculoRepositoryPort vehiculoRepository, CancelacionRepositoryPort cancelacionRepository,
                              CalculadoraDevolucion calculadora, Clock reloj) {
        this.vehiculoRepository = vehiculoRepository;
        this.cancelacionRepository = cancelacionRepository;
        this.calculadora = calculadora;
        this.reloj = reloj;
    }

    @Override
    @Transactional
    public Cancelacion registrar(RegistrarCancelacionCommand solicitud) {
        Vehiculo vehiculo = vehiculoRepository.buscarPorPlaca(solicitud.placa())
                .orElseThrow(() -> new ReglaNegocioException("No existe el vehículo indicado"));
        Poliza poliza = vehiculo.getPoliza();

        LocalDate fechaSolicitud = LocalDate.now(reloj);
        LocalDate fechaEfectiva = fechaEfectiva(solicitud, fechaSolicitud);

        if (fechaEfectiva.isBefore(poliza.getVigenciaDesde()) || fechaEfectiva.isAfter(poliza.getVigenciaHasta())) {
            throw new ReglaNegocioException("La fecha efectiva está por fuera de la vigencia de la póliza");
        }
        if (cancelacionRepository.existsByVehiculoPlacaAndFechaEfectivaBetween(
                vehiculo.getPlaca(), poliza.getVigenciaDesde(), poliza.getVigenciaHasta())) {
            throw new ReglaNegocioException("El vehículo ya tiene una cancelación en esta vigencia");
        }

        long valor = calculadora.calcular(vehiculo, fechaEfectiva, solicitud.motivo());
        String id = String.format("C-%02d-%04d", fechaSolicitud.getYear() % 100,
                cancelacionRepository.siguienteConsecutivo());

        Cancelacion cancelacion = new Cancelacion(id, vehiculo, solicitud.motivo(), fechaSolicitud, fechaEfectiva, valor);
        try {
            return cancelacionRepository.guardar(cancelacion);
        } catch (DataIntegrityViolationException e) {
            throw new ReglaNegocioException("El vehículo ya tiene una cancelación en esta vigencia");
        }
    }

    private LocalDate fechaEfectiva(RegistrarCancelacionCommand solicitud, LocalDate fechaSolicitud) {
        if (solicitud.motivo() == Motivo.REVOCACION_ASEGURADORA) {
            return fechaSolicitud.plusDays(DIAS_PREAVISO_REVOCACION);
        }
        if (solicitud.fechaEfectiva() == null) {
            return fechaSolicitud;
        }
        if (solicitud.fechaEfectiva().isBefore(fechaSolicitud)) {
            throw new ReglaNegocioException("La fecha efectiva no puede ser anterior a la fecha de solicitud");
        }
        return solicitud.fechaEfectiva();
    }
}
