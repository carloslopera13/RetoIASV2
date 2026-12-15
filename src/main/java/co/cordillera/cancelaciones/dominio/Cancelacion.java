package co.cordillera.cancelaciones.dominio;

import co.cordillera.cancelaciones.config.CifradoDatosConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "cancelacion")
public class Cancelacion {

    @Id
    @Column(name = "id", length = 12)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "placa")
    private Vehiculo vehiculo;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo", nullable = false, length = 25)
    private Motivo motivo;

    @Column(name = "vigencia_desde", nullable = false)
    private LocalDate vigenciaDesde;

    @Column(name = "fecha_solicitud", nullable = false)
    private LocalDate fechaSolicitud;

    @Column(name = "fecha_efectiva", nullable = false)
    private LocalDate fechaEfectiva;

    @Column(name = "valor_devolucion")
    private Long valorDevolucion;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 12)
    private EstadoCancelacion estado;

    @Column(name = "beneficiario_tipo_doc", length = 3)
    private String beneficiarioTipoDocumento;

    @Convert(converter = CifradoDatosConverter.class)
    @Column(name = "beneficiario_documento", length = 128)
    private String beneficiarioDocumento;

    @Column(name = "beneficiario_nombre")
    private String beneficiarioNombre;

    @Column(name = "cuenta_banco", length = 40)
    private String cuentaBanco;

    @Column(name = "cuenta_tipo", length = 10)
    private String cuentaTipo;

    @Convert(converter = CifradoDatosConverter.class)
    @Column(name = "cuenta_numero", length = 128)
    private String cuentaNumero;

    @Column(name = "referencia_pago", length = 20)
    private String referenciaPago;

    @Column(name = "id_transferencia", length = 30)
    private String idTransferencia;

    protected Cancelacion() {
    }

    public Cancelacion(String id, Vehiculo vehiculo, Motivo motivo, LocalDate fechaSolicitud,
                       LocalDate fechaEfectiva, Long valorDevolucion) {
        this.id = id;
        this.vehiculo = vehiculo;
        this.vigenciaDesde = vehiculo.getPoliza().getVigenciaDesde();
        this.motivo = motivo;
        this.fechaSolicitud = fechaSolicitud;
        this.fechaEfectiva = fechaEfectiva;
        this.valorDevolucion = valorDevolucion;
        this.estado = valorDevolucion == 0 ? EstadoCancelacion.CERRADA : EstadoCancelacion.CALCULADA;
    }

    public void registrarBeneficiario(String tipoDocumento, String documento, String nombre,
                                      String banco, String tipoCuenta, String numeroCuenta) {
        this.beneficiarioTipoDocumento = tipoDocumento;
        this.beneficiarioDocumento = documento;
        this.beneficiarioNombre = nombre;
        this.cuentaBanco = banco;
        this.cuentaTipo = tipoCuenta;
        this.cuentaNumero = numeroCuenta;
    }

    public void reservarPago(String referencia) {
        this.referenciaPago = referencia;
        this.estado = EstadoCancelacion.EN_PROCESO;
    }

    public void marcarPagada(String referencia, String idTransferencia) {
        this.referenciaPago = referencia;
        this.idTransferencia = idTransferencia;
        this.estado = EstadoCancelacion.PAGADA;
    }

    public void marcarFallida(String referencia) {
        this.referenciaPago = referencia;
        this.estado = EstadoCancelacion.FALLIDA;
    }

    public String getId() { return id; }
    public Vehiculo getVehiculo() { return vehiculo; }
    public Motivo getMotivo() { return motivo; }
    public LocalDate getVigenciaDesde() { return vigenciaDesde; }
    public LocalDate getFechaSolicitud() { return fechaSolicitud; }
    public LocalDate getFechaEfectiva() { return fechaEfectiva; }
    public Long getValorDevolucion() { return valorDevolucion; }
    public EstadoCancelacion getEstado() { return estado; }
    public String getBeneficiarioTipoDocumento() { return beneficiarioTipoDocumento; }
    public String getBeneficiarioDocumento() { return beneficiarioDocumento; }
    public String getBeneficiarioNombre() { return beneficiarioNombre; }
    public String getCuentaBanco() { return cuentaBanco; }
    public String getCuentaTipo() { return cuentaTipo; }
    public String getCuentaNumero() { return cuentaNumero; }
    public String getReferenciaPago() { return referenciaPago; }
    public String getIdTransferencia() { return idTransferencia; }
}
