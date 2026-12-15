package co.cordillera.cancelaciones.domain.model;


import java.time.LocalDate;

public class Poliza {

    private String numero;

    private String tipo;

    private String tomadorNombre;

    private String tomadorDocumento;

    private LocalDate vigenciaDesde;

    private LocalDate vigenciaHasta;


    public Poliza(String numero, String tipo, String tomadorNombre, String tomadorDocumento,
                  LocalDate vigenciaDesde, LocalDate vigenciaHasta) {
        this.numero = numero;
        this.tipo = tipo;
        this.tomadorNombre = tomadorNombre;
        this.tomadorDocumento = tomadorDocumento;
        this.vigenciaDesde = vigenciaDesde;
        this.vigenciaHasta = vigenciaHasta;
    }

    public String getNumero() { return numero; }
    public String getTipo() { return tipo; }
    public String getTomadorNombre() { return tomadorNombre; }
    public String getTomadorDocumento() { return tomadorDocumento; }
    public LocalDate getVigenciaDesde() { return vigenciaDesde; }
    public LocalDate getVigenciaHasta() { return vigenciaHasta; }
}
