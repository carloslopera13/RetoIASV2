package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.web.dto.CancelacionResumen;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

@Service
public class ConsultaCancelacionesService {

    private final CancelacionRepository cancelacionRepository;

    public ConsultaCancelacionesService(CancelacionRepository cancelacionRepository) {
        this.cancelacionRepository = cancelacionRepository;
    }

    @Transactional(readOnly = true)
    public List<CancelacionResumen> porPoliza(String numeroPoliza, LocalDate desde, LocalDate hasta) {
        return cancelacionRepository.findAll().stream()
                .filter(c -> c.getVehiculo().getPoliza().getNumero().equals(numeroPoliza))
                .filter(c -> desde == null || !c.getFechaSolicitud().isBefore(desde))
                .filter(c -> hasta == null || !c.getFechaSolicitud().isAfter(hasta))
                .sorted(Comparator.comparing(Cancelacion::getFechaSolicitud))
                .map(CancelacionResumen::de)
                .toList();
    }
}
