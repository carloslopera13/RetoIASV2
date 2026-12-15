package co.cordillera.cancelaciones.repositorio;

import co.cordillera.cancelaciones.dominio.Vehiculo;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehiculoRepository extends JpaRepository<Vehiculo, String> {
}
