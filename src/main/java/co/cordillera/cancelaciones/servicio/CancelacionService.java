package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.dominio.Motivo;
import co.cordillera.cancelaciones.dominio.Poliza;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.repositorio.VehiculoRepository;
import co.cordillera.cancelaciones.web.dto.SolicitudCancelacion;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

@Service
public class CancelacionService {

    private static final int DIAS_PREAVISO_REVOCACION = 10;

    private final VehiculoRepository vehiculoRepository;
    private final CancelacionRepository cancelacionRepository;
    private final CalculadoraDevolucion calculadora;
    private final Clock reloj;

    public CancelacionService(VehiculoRepository vehiculoRepository, CancelacionRepository cancelacionRepository,
                              CalculadoraDevolucion calculadora, Clock reloj) {
        this.vehiculoRepository = vehiculoRepository;
        this.cancelacionRepository = cancelacionRepository;
        this.calculadora = calculadora;
        this.reloj = reloj;
    }

    @Transactional
    public Cancelacion registrar(SolicitudCancelacion solicitud) {
        Vehiculo vehiculo = vehiculoRepository.findById(solicitud.placa())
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
            return cancelacionRepository.saveAndFlush(cancelacion);
        } catch (DataIntegrityViolationException e) {
            throw new ReglaNegocioException("El vehículo ya tiene una cancelación en esta vigencia");
        }
    }

    private LocalDate fechaEfectiva(SolicitudCancelacion solicitud, LocalDate fechaSolicitud) {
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
