package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CancelacionJpaRepository extends JpaRepository<Cancelacion, String>, CancelacionRepositoryPort {

    @Query(value = "SELECT NEXT VALUE FOR seq_cancelacion", nativeQuery = true)
    Long siguienteConsecutivo();

    boolean existsByVehiculoPlacaAndFechaEfectivaBetween(String placa, LocalDate desde, LocalDate hasta);

    @Query("select c from Cancelacion c join fetch c.vehiculo v join fetch v.poliza where c.id = :id")
    Optional<Cancelacion> buscarConPoliza(@Param("id") String id);

    @Modifying(flushAutomatically = true)
    @Query("update Cancelacion c set c.estado = :nuevo, c.referenciaPago = :referencia "
            + "where c.id = :id and c.estado in :reservables")
    int reservarPago(@Param("id") String id, @Param("referencia") String referencia,
                     @Param("nuevo") EstadoCancelacion nuevo,
                     @Param("reservables") Collection<EstadoCancelacion> reservables);

    @Query("select new co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista("
            + "c.id, v.placa, c.motivo, c.fechaSolicitud, c.fechaEfectiva, c.valorDevolucion, c.estado) "
            + "from Cancelacion c join c.vehiculo v "
            + "where v.poliza.numero = :numero "
            + "and (:desde is null or c.fechaSolicitud >= :desde) "
            + "and (:hasta is null or c.fechaSolicitud <= :hasta) "
            + "order by c.fechaSolicitud, c.id")
    List<CancelacionResumenVista> resumenPorPoliza(@Param("numero") String numero,
                                              @Param("desde") LocalDate desde,
                                              @Param("hasta") LocalDate hasta);

    @Override
    default Cancelacion guardar(Cancelacion cancelacion) {
        return saveAndFlush(cancelacion);
    }
}
