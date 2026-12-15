package co.cordillera.cancelaciones.rendimiento;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.test.StepVerifier;
import org.springframework.test.annotation.DirtiesContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("rendimiento")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ConsultaCancelacionesRendimientoTest {

    private static final String POLIZA_FLOTA = "FL-PERF01";
    private static final int VEHICULOS_FLOTA = 4_500;
    private static final int CANCELACIONES_FLOTA = 15_000;
    private static final int TOTAL_CANCELACIONES = Integer.getInteger("rendimiento.filas", 2_000_000);
    private static final int POLIZAS_RELLENO = 1_000;
    private static final int VEHICULOS_RELLENO = 200_000;
    private static final int CONCURRENCIA = 25;
    private static final int RONDAS_CALENTAMIENTO = 3;
    private static final int RONDAS_MEDIDAS = 8;
    private static final long PRESUPUESTO_P95_MS = 600;

    private static boolean datosCargados;

    @LocalServerPort
    private int puerto;

    @Autowired
    private DatabaseClient db;

    private final HttpClient cliente = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @BeforeAll
    static void reiniciarIndicador() {
        datosCargados = false;
    }

    private void cargarDatos() {
        if (datosCargados) {
            return;
        }
        long inicio = System.nanoTime();
        int relleno = TOTAL_CANCELACIONES - CANCELACIONES_FLOTA;
        ejecutar("INSERT INTO poliza VALUES (?, 'flota', 'Flota sintetica', 'NIT 000000000', "
                + "DATE '2026-01-01', DATE '2026-12-31')", POLIZA_FLOTA);
        ejecutar("INSERT INTO poliza SELECT 'RL-' || LPAD(CAST(X AS VARCHAR), 6, '0'), 'flota', "
                + "'Relleno', 'NIT 000000000', DATE '2026-01-01', DATE '2026-12-31' FROM SYSTEM_RANGE(0, ?)",
                POLIZAS_RELLENO - 1);
        ejecutar("INSERT INTO vehiculo SELECT 'P' || LPAD(CAST(X AS VARCHAR), 5, '0'), ?, 'Camion', "
                + "2022, 3650000, NULL, NULL FROM SYSTEM_RANGE(0, ?)", POLIZA_FLOTA, VEHICULOS_FLOTA - 1);
        ejecutar("INSERT INTO vehiculo SELECT CHAR(66 + CAST(X / 100000 AS INT)) "
                + "|| LPAD(CAST(MOD(X, 100000) AS VARCHAR), 5, '0'), "
                + "'RL-' || LPAD(CAST(MOD(X, ?) AS VARCHAR), 6, '0'), 'Automovil', 2020, 1500000, NULL, NULL "
                + "FROM SYSTEM_RANGE(0, ?)", POLIZAS_RELLENO, VEHICULOS_RELLENO - 1);
        ejecutar("INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, "
                + "fecha_efectiva, valor_devolucion, estado) SELECT 'T' || LPAD(CAST(X AS VARCHAR), 9, '0'), "
                + "'P' || LPAD(CAST(MOD(X, ?) AS VARCHAR), 5, '0'), "
                + "DATEADD('YEAR', -CAST(X / ? AS INT), DATE '2026-01-01'), 'SOLICITUD_TOMADOR', "
                + "DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2026-01-01'), "
                + "DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2026-01-01'), 1000000, 'CALCULADA' "
                + "FROM SYSTEM_RANGE(0, ?)", VEHICULOS_FLOTA, VEHICULOS_FLOTA, CANCELACIONES_FLOTA - 1);
        ejecutar("INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, "
                + "fecha_efectiva, valor_devolucion, estado) SELECT 'F' || LPAD(CAST(X AS VARCHAR), 9, '0'), "
                + "CHAR(66 + CAST(MOD(X, ?) / 100000 AS INT)) "
                + "|| LPAD(CAST(MOD(MOD(X, ?), 100000) AS VARCHAR), 5, '0'), "
                + "DATEADD('YEAR', -CAST(X / ? AS INT), DATE '2026-01-01'), 'SOLICITUD_TOMADOR', "
                + "DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2016-01-01'), "
                + "DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2016-01-01'), 500000, 'PAGADA' "
                + "FROM SYSTEM_RANGE(0, ?)", VEHICULOS_RELLENO, VEHICULOS_RELLENO, VEHICULOS_RELLENO, relleno - 1);
        AtomicLong filas = new AtomicLong();
        StepVerifier.create(db.sql("SELECT COUNT(*) FROM cancelacion").map(fila -> fila.get(0, Long.class)).one())
                .consumeNextWith(filas::set).verifyComplete();
        System.out.printf("RENDIMIENTO carga: filas_cancelacion=%d t=%d ms%n", filas.get(),
                (System.nanoTime() - inicio) / 1_000_000);
        datosCargados = true;
    }

    private void ejecutar(String sql, Object... parametros) {
        String nativo = sql;
        for (int i = 1; i <= parametros.length; i++) {
            nativo = nativo.replaceFirst("\\?", java.util.regex.Matcher.quoteReplacement("$" + i));
        }
        DatabaseClient.GenericExecuteSpec sentencia = db.sql(nativo);
        for (int i = 0; i < parametros.length; i++) {
            sentencia = sentencia.bind(i, parametros[i]);
        }
        StepVerifier.create(sentencia.fetch().rowsUpdated()).expectNextCount(1).verifyComplete();
    }

    @Test
    void debeResponderConP95MenorA600ms_cuando25ConsultasConcurrentesPidenLaFlotaDe15000Cancelaciones()
            throws Exception {
        cargarDatos();
        URI uri = URI.create("http://localhost:" + puerto + "/polizas/" + POLIZA_FLOTA + "/cancelaciones");
        ejecutarRondas(uri, RONDAS_CALENTAMIENTO);

        List<Medicion> mediciones = ejecutarRondas(uri, RONDAS_MEDIDAS);

        List<Long> tiempos = new ArrayList<>(mediciones.stream().map(Medicion::milisegundos).toList());
        Collections.sort(tiempos);
        long rechazadas = mediciones.stream().filter(m -> m.estado() == 503).count();
        long p50 = percentil(tiempos, 50);
        long p95 = percentil(tiempos, 95);
        long maximo = tiempos.get(tiempos.size() - 1);
        System.out.printf("RENDIMIENTO resultado: peticiones=%d concurrencia=%d p50=%d ms p95=%d ms max=%d ms "
                + "rechazadas_503=%d bytes=%d%n", mediciones.size(), CONCURRENCIA, p50, p95, maximo, rechazadas,
                mediciones.get(0).bytes());
        assertThat(mediciones).allMatch(m -> m.estado() == 200);
        assertThat(mediciones.get(0).bytes()).isGreaterThan(CANCELACIONES_FLOTA * 100);
        assertThat(p95).isLessThan(PRESUPUESTO_P95_MS);
    }

    private List<Medicion> ejecutarRondas(URI uri, int rondas) throws Exception {
        List<Medicion> mediciones = new ArrayList<>();
        ExecutorService hilos = Executors.newFixedThreadPool(CONCURRENCIA);
        try {
            for (int ronda = 0; ronda < rondas; ronda++) {
                List<Callable<Medicion>> peticiones = new ArrayList<>();
                for (int i = 0; i < CONCURRENCIA; i++) {
                    peticiones.add(() -> consultar(uri));
                }
                for (Future<Medicion> resultado : hilos.invokeAll(peticiones)) {
                    mediciones.add(resultado.get());
                }
            }
        } finally {
            hilos.shutdown();
        }
        return mediciones;
    }

    private Medicion consultar(URI uri) throws Exception {
        long inicio = System.nanoTime();
        HttpResponse<byte[]> respuesta = cliente.send(HttpRequest.newBuilder(uri).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        return new Medicion(respuesta.statusCode(), (System.nanoTime() - inicio) / 1_000_000,
                respuesta.body().length);
    }

    private static long percentil(List<Long> ordenados, int percentil) {
        int indice = (int) Math.ceil(percentil / 100.0 * ordenados.size()) - 1;
        return ordenados.get(Math.max(indice, 0));
    }

    private record Medicion(int estado, long milisegundos, int bytes) {
    }
}
