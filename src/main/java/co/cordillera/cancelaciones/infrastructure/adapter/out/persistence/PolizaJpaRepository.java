package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import co.cordillera.cancelaciones.domain.model.Poliza;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolizaJpaRepository extends JpaRepository<Poliza, String> {
}
