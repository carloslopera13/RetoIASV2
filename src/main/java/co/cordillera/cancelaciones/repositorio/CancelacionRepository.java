package co.cordillera.cancelaciones.repositorio;

import co.cordillera.cancelaciones.dominio.Cancelacion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;

public interface CancelacionRepository extends JpaRepository<Cancelacion, String> {

    @Query(value = "SELECT NEXT VALUE FOR seq_cancelacion", nativeQuery = true)
    Long siguienteConsecutivo();

    boolean existsByVehiculoPlacaAndFechaEfectivaBetween(String placa, LocalDate desde, LocalDate hasta);
}
