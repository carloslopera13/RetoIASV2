package co.cordillera.cancelaciones.domain.model;


import java.time.LocalDate;

public class Vehiculo {

    private String placa;

    private Poliza poliza;

    private String marcaLinea;

    private Integer modelo;

    /** Prima anual del vehículo en pesos. */
    private Long primaAnual;

    /** Tipo del último siniestro indemnizado en la vigencia: PPD, PTD o HURTO. Nulo si no hubo. */
    private String siniestroTipo;

    private LocalDate siniestroFecha;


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
