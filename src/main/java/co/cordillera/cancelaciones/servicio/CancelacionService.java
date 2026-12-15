package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.dominio.Vehiculo;
import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.repositorio.VehiculoRepository;
import co.cordillera.cancelaciones.web.dto.SolicitudCancelacion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

@Service
public class CancelacionService {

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
                .orElseThrow(() -> new NoEncontradoException("No existe el vehículo " + solicitud.placa()));

        LocalDate fechaSolicitud = LocalDate.now(reloj);
        LocalDate fechaEfectiva = solicitud.fechaEfectiva() != null ? solicitud.fechaEfectiva() : fechaSolicitud;

        if (fechaEfectiva.isAfter(vehiculo.getPoliza().getVigenciaHasta())) {
            throw new ReglaNegocioException("La fecha efectiva está por fuera de la vigencia de la póliza");
        }

        long valor = calculadora.calcular(vehiculo, fechaEfectiva, solicitud.motivo());
        String id = String.format("C-%02d-%04d", fechaSolicitud.getYear() % 100,
                cancelacionRepository.siguienteConsecutivo());

        Cancelacion cancelacion = new Cancelacion(id, vehiculo, solicitud.motivo(), fechaSolicitud, fechaEfectiva, valor);
        return cancelacionRepository.save(cancelacion);
    }
}
