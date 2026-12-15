package co.cordillera.cancelaciones.servicio;

import co.cordillera.cancelaciones.repositorio.CancelacionRepository;
import co.cordillera.cancelaciones.web.dto.CancelacionResumen;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
public class ConsultaCancelacionesService {

    private final CancelacionRepository cancelacionRepository;

    public ConsultaCancelacionesService(CancelacionRepository cancelacionRepository) {
        this.cancelacionRepository = cancelacionRepository;
    }

    public List<CancelacionResumen> porPoliza(String numeroPoliza, LocalDate desde, LocalDate hasta) {
        return cancelacionRepository.resumenPorPoliza(numeroPoliza, desde, hasta);
    }
}
