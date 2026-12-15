package co.cordillera.cancelaciones.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "poliza")
public class Poliza {

    @Id
    @Column(name = "numero", length = 12)
    private String numero;

    @Column(name = "tipo", nullable = false, length = 12)
    private String tipo;

    @Column(name = "tomador_nombre", nullable = false)
    private String tomadorNombre;

    @Column(name = "tomador_documento", nullable = false, length = 20)
    private String tomadorDocumento;

    @Column(name = "vigencia_desde", nullable = false)
    private LocalDate vigenciaDesde;

    @Column(name = "vigencia_hasta", nullable = false)
    private LocalDate vigenciaHasta;

    protected Poliza() {
    }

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
