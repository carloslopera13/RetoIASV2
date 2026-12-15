package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import co.cordillera.cancelaciones.application.port.out.VehiculoRepositoryPort;
import co.cordillera.cancelaciones.domain.model.Poliza;
import co.cordillera.cancelaciones.domain.model.Vehiculo;
import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.LocalDate;

@Component
public class VehiculoR2dbcAdapter implements VehiculoRepositoryPort {

    static final String COLUMNAS_VEHICULO_POLIZA = "v.placa, v.marca_linea, v.modelo, v.prima_anual, v.siniestro_tipo, "
            + "v.siniestro_fecha, p.numero, p.tipo, p.tomador_nombre, p.tomador_documento, p.vigencia_desde AS p_desde, "
            + "p.vigencia_hasta AS p_hasta";

    private final DatabaseClient db;

    public VehiculoR2dbcAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Vehiculo> buscarPorPlaca(String placa) {
        return db.sql("SELECT " + COLUMNAS_VEHICULO_POLIZA
                        + " FROM vehiculo v JOIN poliza p ON p.numero = v.poliza_numero WHERE v.placa = :placa")
                .bind("placa", placa)
                .map(VehiculoR2dbcAdapter::vehiculo)
                .one();
    }

    static Vehiculo vehiculo(Readable fila) {
        Poliza poliza = new Poliza(fila.get("numero", String.class), fila.get("tipo", String.class),
                fila.get("tomador_nombre", String.class), fila.get("tomador_documento", String.class),
                fila.get("p_desde", LocalDate.class), fila.get("p_hasta", LocalDate.class));
        return new Vehiculo(fila.get("placa", String.class), poliza, fila.get("marca_linea", String.class),
                fila.get("modelo", Integer.class), fila.get("prima_anual", Long.class),
                fila.get("siniestro_tipo", String.class), fila.get("siniestro_fecha", LocalDate.class));
    }
}
