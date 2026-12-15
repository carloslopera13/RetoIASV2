package co.cordillera.cancelaciones.repositorio;

import co.cordillera.cancelaciones.dominio.Poliza;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolizaRepository extends JpaRepository<Poliza, String> {
}
