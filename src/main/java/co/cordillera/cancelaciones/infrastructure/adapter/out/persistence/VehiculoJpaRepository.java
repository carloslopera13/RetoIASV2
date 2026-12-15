package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import co.cordillera.cancelaciones.application.port.out.VehiculoRepositoryPort;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VehiculoJpaRepository extends JpaRepository<Vehiculo, String>, VehiculoRepositoryPort {

    @Override
    default Optional<Vehiculo> buscarPorPlaca(String placa) {
        return findById(placa);
    }
}
