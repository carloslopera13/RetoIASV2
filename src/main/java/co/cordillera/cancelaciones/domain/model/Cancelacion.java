package co.cordillera.cancelaciones.domain.model;


import java.time.LocalDate;

public class Cancelacion {

    private String id;

    private Vehiculo vehiculo;

    private Motivo motivo;

    private LocalDate vigenciaDesde;

    private LocalDate fechaSolicitud;

    private LocalDate fechaEfectiva;

    private Long valorDevolucion;

    private EstadoCancelacion estado;

    private String beneficiarioTipoDocumento;

    private String beneficiarioDocumento;

    private String beneficiarioNombre;

    private String cuentaBanco;

    private String cuentaTipo;

    private String cuentaNumero;

    private String referenciaPago;

    private String idTransferencia;

    private Cancelacion() {
    }

    public static Cancelacion reconstruir(String id, Vehiculo vehiculo, Motivo motivo, LocalDate vigenciaDesde,
                                          LocalDate fechaSolicitud, LocalDate fechaEfectiva, Long valorDevolucion,
                                          EstadoCancelacion estado, String referenciaPago, String idTransferencia) {
        Cancelacion c = new Cancelacion();
        c.id = id;
        c.vehiculo = vehiculo;
        c.motivo = motivo;
        c.vigenciaDesde = vigenciaDesde;
        c.fechaSolicitud = fechaSolicitud;
        c.fechaEfectiva = fechaEfectiva;
        c.valorDevolucion = valorDevolucion;
        c.estado = estado;
        c.referenciaPago = referenciaPago;
        c.idTransferencia = idTransferencia;
        return c;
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
