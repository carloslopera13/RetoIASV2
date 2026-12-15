package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.domain.model.Cancelacion;
import co.cordillera.cancelaciones.domain.model.EstadoCancelacion;
import co.cordillera.cancelaciones.domain.model.Motivo;
import io.r2dbc.spi.Readable;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Component
public class CancelacionR2dbcAdapter implements CancelacionRepositoryPort {

    private static final String INSERTAR = "INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, "
            + "fecha_efectiva, valor_devolucion, estado) VALUES (:id, :placa, :vigenciaDesde, :motivo, :fechaSolicitud, "
            + ":fechaEfectiva, :valorDevolucion, :estado)";
    private static final String ACTUALIZAR = "UPDATE cancelacion SET estado = :estado, beneficiario_tipo_doc = :tipoDoc, "
            + "beneficiario_documento = :documento, beneficiario_nombre = :nombre, cuenta_banco = :banco, "
            + "cuenta_tipo = :tipoCuenta, cuenta_numero = :cuenta, referencia_pago = :referencia, "
            + "id_transferencia = :idTransferencia WHERE id = :id";
    private static final String BUSCAR_CON_POLIZA = "SELECT c.*, " + VehiculoR2dbcAdapter.COLUMNAS_VEHICULO_POLIZA
            + " FROM cancelacion c JOIN vehiculo v ON v.placa = c.placa JOIN poliza p ON p.numero = v.poliza_numero"
            + " WHERE c.id = :id";
    private static final String RESUMEN = "SELECT c.id, v.placa, c.motivo, c.fecha_solicitud, c.fecha_efectiva, "
            + "c.valor_devolucion, c.estado FROM cancelacion c JOIN vehiculo v ON v.placa = c.placa "
            + "WHERE v.poliza_numero = :numero";
    private static final String FILTRO_DESDE = " AND c.fecha_solicitud >= :desde";
    private static final String FILTRO_HASTA = " AND c.fecha_solicitud <= :hasta";
    private static final String ORDEN_RESUMEN = " ORDER BY c.fecha_solicitud, c.id";

    private final DatabaseClient db;
    private final CifradoDatosConverter cifrado;

    public CancelacionR2dbcAdapter(DatabaseClient db, CifradoDatosConverter cifrado) {
        this.db = db;
        this.cifrado = cifrado;
    }

    @Override
    public Mono<Long> siguienteConsecutivo() {
        return db.sql("SELECT NEXT VALUE FOR seq_cancelacion").map(fila -> fila.get(0, Long.class)).one();
    }

    @Override
    public Mono<Boolean> existsByVehiculoPlacaAndFechaEfectivaBetween(String placa, LocalDate desde, LocalDate hasta) {
        return db.sql("SELECT COUNT(*) FROM cancelacion WHERE placa = :placa AND fecha_efectiva BETWEEN :desde AND :hasta")
                .bind("placa", placa).bind("desde", desde).bind("hasta", hasta)
                .map(fila -> fila.get(0, Long.class))
                .one()
                .map(total -> total > 0);
    }

    @Override
    public Mono<Cancelacion> buscarConPoliza(String id) {
        return db.sql(BUSCAR_CON_POLIZA).bind("id", id).map(this::cancelacion).one();
    }

    @Override
    public Mono<Integer> reservarPago(String id, String referencia, EstadoCancelacion nuevo,
                                      Collection<EstadoCancelacion> reservables) {
        List<String> estados = reservables.stream().map(Enum::name).toList();
        return db.sql("UPDATE cancelacion SET estado = :nuevo, referencia_pago = :referencia "
                        + "WHERE id = :id AND estado IN (:reservables)")
                .bind("nuevo", nuevo.name()).bind("referencia", referencia).bind("id", id)
                .bind("reservables", estados)
                .fetch().rowsUpdated()
                .map(Long::intValue);
    }

    @Override
    public Flux<CancelacionResumenVista> resumenPorPoliza(String numero, LocalDate desde, LocalDate hasta) {
        String sql = RESUMEN + (desde != null ? FILTRO_DESDE : "") + (hasta != null ? FILTRO_HASTA : "") + ORDEN_RESUMEN;
        DatabaseClient.GenericExecuteSpec consulta = db.sql(sql).bind("numero", numero);
        if (desde != null) {
            consulta = consulta.bind("desde", desde);
        }
        if (hasta != null) {
            consulta = consulta.bind("hasta", hasta);
        }
        return consulta.map(fila -> new CancelacionResumenVista(fila.get(0, String.class),
                        fila.get(1, String.class), fila.get(2, String.class),
                        fila.get(3, LocalDate.class), fila.get(4, LocalDate.class),
                        fila.get(5, Long.class), fila.get(6, String.class)))
                .all().subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic());
    }

    @Override
    public Mono<Cancelacion> guardar(Cancelacion c) {
        DatabaseClient.GenericExecuteSpec insertar = db.sql(INSERTAR)
                .bind("id", c.getId()).bind("placa", c.getVehiculo().getPlaca())
                .bind("vigenciaDesde", c.getVigenciaDesde()).bind("motivo", c.getMotivo().name())
                .bind("fechaSolicitud", c.getFechaSolicitud()).bind("fechaEfectiva", c.getFechaEfectiva())
                .bind("estado", c.getEstado().name());
        insertar = c.getValorDevolucion() == null ? insertar.bindNull("valorDevolucion", Long.class)
                : insertar.bind("valorDevolucion", c.getValorDevolucion());
        return insertar.fetch().rowsUpdated().thenReturn(c);
    }

    @Override
    public Mono<Cancelacion> actualizar(Cancelacion c) {
        DatabaseClient.GenericExecuteSpec actualizar = db.sql(ACTUALIZAR)
                .bind("id", c.getId()).bind("estado", c.getEstado().name());
        actualizar = enlazar(actualizar, "tipoDoc", c.getBeneficiarioTipoDocumento());
        actualizar = enlazar(actualizar, "documento", cifrado.convertToDatabaseColumn(c.getBeneficiarioDocumento()));
        actualizar = enlazar(actualizar, "nombre", c.getBeneficiarioNombre());
        actualizar = enlazar(actualizar, "banco", c.getCuentaBanco());
        actualizar = enlazar(actualizar, "tipoCuenta", c.getCuentaTipo());
        actualizar = enlazar(actualizar, "cuenta", cifrado.convertToDatabaseColumn(c.getCuentaNumero()));
        actualizar = enlazar(actualizar, "referencia", c.getReferenciaPago());
        actualizar = enlazar(actualizar, "idTransferencia", c.getIdTransferencia());
        return actualizar.fetch().rowsUpdated().thenReturn(c);
    }

    private static DatabaseClient.GenericExecuteSpec enlazar(DatabaseClient.GenericExecuteSpec spec, String nombre,
                                                             String valor) {
        return valor == null ? spec.bindNull(nombre, String.class) : spec.bind(nombre, valor);
    }

    private Cancelacion cancelacion(Readable fila) {
        Cancelacion c = Cancelacion.reconstruir(fila.get("id", String.class), VehiculoR2dbcAdapter.vehiculo(fila),
                Motivo.valueOf(fila.get("motivo", String.class)), fila.get("vigencia_desde", LocalDate.class),
                fila.get("fecha_solicitud", LocalDate.class), fila.get("fecha_efectiva", LocalDate.class),
                fila.get("valor_devolucion", Long.class), EstadoCancelacion.valueOf(fila.get("estado", String.class)),
                fila.get("referencia_pago", String.class), fila.get("id_transferencia", String.class));
        c.registrarBeneficiario(fila.get("beneficiario_tipo_doc", String.class),
                cifrado.convertToEntityAttribute(fila.get("beneficiario_documento", String.class)),
                fila.get("beneficiario_nombre", String.class), fila.get("cuenta_banco", String.class),
                fila.get("cuenta_tipo", String.class),
                cifrado.convertToEntityAttribute(fila.get("cuenta_numero", String.class)));
        return c;
    }
}
