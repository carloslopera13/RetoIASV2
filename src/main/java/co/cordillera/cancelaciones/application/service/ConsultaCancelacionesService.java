package co.cordillera.cancelaciones.application.service;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import co.cordillera.cancelaciones.application.port.in.ConsultarCancelacionesUseCase;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.LocalDate;

@Service
public class ConsultaCancelacionesService implements ConsultarCancelacionesUseCase {

    private final CancelacionRepositoryPort cancelacionRepository;
    private final LimiteConsultasConcurrentes limiteConsultas;

    public ConsultaCancelacionesService(CancelacionRepositoryPort cancelacionRepository,
                                        LimiteConsultasConcurrentes limiteConsultas) {
        this.cancelacionRepository = cancelacionRepository;
        this.limiteConsultas = limiteConsultas;
    }

    @Override
    public Flux<CancelacionResumenVista> porPoliza(String numeroPoliza, LocalDate desde, LocalDate hasta) {
        return limiteConsultas.ejecutar(() -> cancelacionRepository.resumenPorPoliza(numeroPoliza, desde, hasta));
    }
}
