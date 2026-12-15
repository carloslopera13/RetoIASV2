package co.cordillera.cancelaciones.infrastructure.adapter.out.persistence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class CifradoDatosConverterTest {

    private static final String CLAVE_DE_PRUEBA = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    private final CifradoDatosConverter converter = new CifradoDatosConverter(CLAVE_DE_PRUEBA);

    @Test
    void debeGuardarCifradoYRecuperarElValor_cuandoSeCifraUnDocumento() {
        String documento = "1036625417";

        String columna = converter.convertToDatabaseColumn(documento);

        assertThat(columna).doesNotContain(documento).hasSizeLessThanOrEqualTo(128);
        assertThat(converter.convertToEntityAttribute(columna)).isEqualTo(documento);
    }

    @Test
    void debeProducirTextosCifradosDistintos_cuandoSeCifraDosVecesElMismoValor() {
        String cuenta = "48127730915";

        String primero = converter.convertToDatabaseColumn(cuenta);
        String segundo = converter.convertToDatabaseColumn(cuenta);

        assertThat(primero).isNotEqualTo(segundo);
    }

    @Test
    void debeFallar_cuandoElTextoCifradoFueAlterado() {
        String columna = converter.convertToDatabaseColumn("1036625417");
        char original = columna.charAt(10);
        String alterada = columna.substring(0, 10) + (original == 'A' ? 'B' : 'A') + columna.substring(11);

        Throwable error = catchThrowable(() -> converter.convertToEntityAttribute(alterada));

        assertThat(error).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void debeConservarNulos_cuandoNoHayValor() {
        String columna = converter.convertToDatabaseColumn(null);

        assertThat(columna).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
