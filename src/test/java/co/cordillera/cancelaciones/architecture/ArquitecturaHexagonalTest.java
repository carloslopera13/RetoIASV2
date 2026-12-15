package co.cordillera.cancelaciones.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "co.cordillera.cancelaciones", importOptions = {ImportOption.DoNotIncludeTests.class, ArquitecturaHexagonalTest.SinClasesDePrueba.class})
class ArquitecturaHexagonalTest {

    @ArchTest
    static final ArchRule elDominioNoDependeDeSpringNiDeOtrasCapas = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "..application..", "..infrastructure..");

    @ArchTest
    static final ArchRule laAplicacionNoDependeDeInfraestructuraNiDeSpringWeb = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..infrastructure..", "org.springframework.web..", "org.springframework.data..");

    @ArchTest
    static final ArchRule losAdaptadoresWebSoloUsanPuertosDeEntrada = noClasses()
            .that().resideInAPackage("..infrastructure.adapter.in.web..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..application.service..", "..application.port.out..", "..infrastructure.adapter.out..");

    @ArchTest
    static final ArchRule soloLaInfraestructuraUsaPagosRedYSpringData = noClasses()
            .that().resideOutsideOfPackage("..infrastructure..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..infrastructure.adapter.out.pagosred..", "org.springframework.data..");

    @ArchTest
    static final ArchRule nadaDependeDeTecnologiasBloqueantes = noClasses()
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web.servlet..", "jakarta.servlet..", "jakarta.persistence..",
                    "java.sql..", "org.springframework.jdbc..")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("org.springframework.web.client.RestTemplate");

    public static final class SinClasesDePrueba implements ImportOption {

        @Override
        public boolean includes(Location location) {
            return !location.contains("/classes/java/test/");
        }
    }
}
