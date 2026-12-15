package co.cordillera.cancelaciones.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "vehiculo")
public class Vehiculo {

    @Id
    @Column(name = "placa", length = 6)
    private String placa;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poliza_numero")
    private Poliza poliza;

    @Column(name = "marca_linea", nullable = false)
    private String marcaLinea;

    @Column(name = "modelo", nullable = false)
    private Integer modelo;

    /** Prima anual del vehículo en pesos. */
    @Column(name = "prima_anual", nullable = false)
    private Long primaAnual;

    /** Tipo del último siniestro indemnizado en la vigencia: PPD, PTD o HURTO. Nulo si no hubo. */
    @Column(name = "siniestro_tipo", length = 5)
    private String siniestroTipo;

    @Column(name = "siniestro_fecha")
    private LocalDate siniestroFecha;

    protected Vehiculo() {
    }

    public Vehiculo(String placa, Poliza poliza, String marcaLinea, Integer modelo, Long primaAnual,
                    String siniestroTipo, LocalDate siniestroFecha) {
        this.placa = placa;
        this.poliza = poliza;
        this.marcaLinea = marcaLinea;
        this.modelo = modelo;
        this.primaAnual = primaAnual;
        this.siniestroTipo = siniestroTipo;
        this.siniestroFecha = siniestroFecha;
    }

    public String getPlaca() { return placa; }
    public Poliza getPoliza() { return poliza; }
    public String getMarcaLinea() { return marcaLinea; }
    public Integer getModelo() { return modelo; }
    public Long getPrimaAnual() { return primaAnual; }
    public String getSiniestroTipo() { return siniestroTipo; }
    public LocalDate getSiniestroFecha() { return siniestroFecha; }
}
