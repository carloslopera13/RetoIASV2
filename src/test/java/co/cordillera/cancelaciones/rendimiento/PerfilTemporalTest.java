package co.cordillera.cancelaciones.rendimiento;

import co.cordillera.cancelaciones.application.port.in.CancelacionResumenVista;
import co.cordillera.cancelaciones.application.port.out.CancelacionRepositoryPort;
import co.cordillera.cancelaciones.infrastructure.adapter.in.web.dto.CancelacionResumen;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.annotation.DirtiesContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

@Tag("rendimiento")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PerfilTemporalTest {

    private static final String SQL = "SELECT c.id, v.placa, c.motivo, c.fecha_solicitud, c.fecha_efectiva, "
            + "c.valor_devolucion, c.estado FROM cancelacion c JOIN vehiculo v ON v.placa = c.placa "
            + "WHERE v.poliza_numero = ? ORDER BY c.fecha_solicitud, c.id";
    private static final String POLIZA = "FL-PERF01";
    private static final int TOTAL = Integer.getInteger("rendimiento.filas", 2_000_000);

    @LocalServerPort
    int puerto;
    @Autowired
    DatabaseClient db;
    @Autowired
    CancelacionRepositoryPort repo;
    @Autowired
    ObjectMapper mapper;

    @Test
    void perfil() throws Exception {
        cargar();
        if (System.getenv("PERFIL_SOLO_HTTP") != null) {
            cargaHttp();
            return;
        }
        try (Connection jdbc = DriverManager.getConnection("jdbc:h2:mem:cancelaciones", "sa", "")) {
            try (ResultSet rs = jdbc.createStatement().executeQuery("EXPLAIN " + SQL.replace("?", "'" + POLIZA + "'"))) {
                rs.next();
                System.out.println("PERFIL plan: " + rs.getString(1));
            }
            medir("jdbc_consulta_y_mapeo", () -> jdbcConsulta(jdbc));
        }
        String r2 = SQL.replace("?", ":n");
        medir("r2dbc_solo_id", () -> db.sql(r2).bind("n", POLIZA).map(f -> f.get(0, String.class)).all().collectList().block().size());
        medir("r2dbc_adaptador", () -> repo.resumenPorPoliza(POLIZA, null, null).collectList().block().size());
        List<CancelacionResumenVista> vistas = repo.resumenPorPoliza(POLIZA, null, null).collectList().block();
        medir("mapeo_dto", () -> vistas.stream().map(CancelacionResumen::de).toList().size());
        List<CancelacionResumen> dtos = vistas.stream().map(CancelacionResumen::de).toList();
        medir("jackson_lista", () -> {
            try {
                return mapper.writeValueAsBytes(dtos).length;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        HttpClient cliente = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        URI uri = URI.create("http://localhost:" + puerto + "/polizas/" + POLIZA + "/cancelaciones");
        medir("http_get_aislado", () -> {
            try {
                return cliente.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofByteArray()).body().length;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        medir("r2dbc_get_sin_clase", () -> db.sql(r2).bind("n", POLIZA).map(f -> new CancelacionResumenVista((String) f.get(0), (String) f.get(1), (String) f.get(2), (LocalDate) f.get(3), (LocalDate) f.get(4), (Long) f.get(5), (String) f.get(6))).all().collectList().block().size());
        medir("r2dbc_una_columna_sql", () -> db.sql("SELECT c.id FROM cancelacion c JOIN vehiculo v ON v.placa = c.placa WHERE v.poliza_numero = :n ORDER BY c.fecha_solicitud, c.id").bind("n", POLIZA).map(f -> f.get(0, String.class)).all().collectList().block().size());
        concurrente("jackson_25", 25, () -> { try { return mapper.writeValueAsBytes(dtos).length; } catch (Exception e) { throw new IllegalStateException(e); } });
        concurrente("jackson_5", 5, () -> { try { return mapper.writeValueAsBytes(dtos).length; } catch (Exception e) { throw new IllegalStateException(e); } });
        concurrente("http_25_actual", 25, () -> { try { return cliente.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofByteArray()).body().length; } catch (Exception e) { throw new IllegalStateException(e); } });
        concurrente("r2dbc_adaptador_25_sin_bulkhead", 25, () -> repo.resumenPorPoliza(POLIZA, null, null).collectList().block().size());
        concurrente("r2dbc_adaptador_10_sin_bulkhead", 10, () -> repo.resumenPorPoliza(POLIZA, null, null).collectList().block().size());
        concurrente("r2dbc_adaptador_5_sin_bulkhead", 5, () -> repo.resumenPorPoliza(POLIZA, null, null).collectList().block().size());
        try (Connection jdbc = DriverManager.getConnection("jdbc:h2:mem:cancelaciones", "sa", "")) {
            concurrente("jdbc_25_una_conexion_por_hilo", 25, () -> {
                try (Connection c = DriverManager.getConnection("jdbc:h2:mem:cancelaciones", "sa", "")) {
                    return jdbcConsulta(c);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    @Autowired
    org.springframework.core.env.Environment env;

    private void cargaHttp() throws Exception {
        jdk.jfr.Recording grabacion = new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
        grabacion.start();
        try { cargaHttpMedida(); } finally { grabacion.dump(java.nio.file.Path.of("C:/Users/Public/perfil.jfr")); grabacion.close(); }
    }

    private void cargaHttpMedida() throws Exception {
        System.out.printf("PERFIL config: bulkhead=%s pool=%s inicial=%s%n", env.getProperty("cancelaciones.consulta.max-concurrentes"), env.getProperty("spring.r2dbc.pool.max-size"), env.getProperty("spring.r2dbc.pool.initial-size"));
        HttpClient cliente = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        URI uri = URI.create("http://localhost:" + puerto + "/polizas/" + POLIZA + "/cancelaciones");
        ExecutorService hilos = Executors.newFixedThreadPool(25);
        List<long[]> res = new ArrayList<>();
        for (int ronda = 0; ronda < 11; ronda++) {
            List<Callable<long[]>> tareas = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                tareas.add(() -> {
                    long ini = System.nanoTime();
                    HttpResponse<byte[]> r = cliente.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                    return new long[] {(System.nanoTime() - ini) / 1_000_000, r.statusCode(), r.body().length};
                });
            }
            for (Future<long[]> f : hilos.invokeAll(tareas)) {
                if (ronda >= 3) {
                    res.add(f.get());
                }
            }
        }
        hilos.shutdown();
        List<Long> t = new ArrayList<>(res.stream().map(x -> x[0]).sorted().toList());
        System.out.printf("PERFIL http25: n=%d p50=%d p95=%d max=%d 503=%d bytes=%d%n", t.size(), t.get((int) Math.ceil(0.5 * t.size()) - 1), t.get((int) Math.ceil(0.95 * t.size()) - 1), t.get(t.size() - 1), res.stream().filter(x -> x[1] == 503).count(), res.get(0)[2]);
    }

    private static int jdbcConsulta(Connection jdbc) {
        try (PreparedStatement ps = jdbc.prepareStatement(SQL)) {
            ps.setString(1, POLIZA);
            List<CancelacionResumenVista> l = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    l.add(new CancelacionResumenVista(rs.getString(1), rs.getString(2), rs.getString(3),
                            rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class), rs.getLong(6), rs.getString(7)));
                }
            }
            return l.size();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void medir(String nombre, Supplier<Integer> accion) {
        for (int i = 0; i < 5; i++) {
            accion.get();
        }
        long[] t = new long[15];
        int n = 0;
        for (int i = 0; i < t.length; i++) {
            long ini = System.nanoTime();
            n = accion.get();
            t[i] = (System.nanoTime() - ini) / 1_000;
        }
        Arrays.sort(t);
        System.out.printf("PERFIL %s: n=%d mediana=%.1f ms min=%.1f ms max=%.1f ms%n", nombre, n, t[7] / 1000.0,
                t[0] / 1000.0, t[14] / 1000.0);
    }

    private static void concurrente(String nombre, int hilosN, Supplier<Integer> accion) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(hilosN);
        List<Long> todos = new ArrayList<>();
        for (int ronda = 0; ronda < 6; ronda++) {
            List<Callable<Long>> tareas = new ArrayList<>();
            for (int i = 0; i < hilosN; i++) {
                tareas.add(() -> {
                    long ini = System.nanoTime();
                    accion.get();
                    return (System.nanoTime() - ini) / 1_000_000;
                });
            }
            for (Future<Long> f : hilos.invokeAll(tareas)) {
                if (ronda >= 2) {
                    todos.add(f.get());
                }
            }
        }
        hilos.shutdown();
        todos.sort(Long::compare);
        System.out.printf("PERFIL %s: p50=%d p95=%d max=%d ms%n", nombre, todos.get(todos.size() / 2),
                todos.get((int) Math.ceil(0.95 * todos.size()) - 1), todos.get(todos.size() - 1));
    }

    private void cargar() {
        long inicio = System.nanoTime();
        int vehFlota = 4500, canFlota = 15000, polRel = 1000, vehRel = 200000;
        int relleno = TOTAL - canFlota;
        ejecutar("INSERT INTO poliza VALUES ($1, 'flota', 'Flota sintetica', 'NIT 000000000', DATE '2026-01-01', DATE '2026-12-31')", POLIZA);
        ejecutar("INSERT INTO poliza SELECT 'RL-' || LPAD(CAST(X AS VARCHAR), 6, '0'), 'flota', 'Relleno', 'NIT 000000000', DATE '2026-01-01', DATE '2026-12-31' FROM SYSTEM_RANGE(0, $1)", polRel - 1);
        ejecutar("INSERT INTO vehiculo SELECT 'P' || LPAD(CAST(X AS VARCHAR), 5, '0'), $1, 'Camion', 2022, 3650000, NULL, NULL FROM SYSTEM_RANGE(0, $2)", POLIZA, vehFlota - 1);
        ejecutar("INSERT INTO vehiculo SELECT CHAR(66 + CAST(X / 100000 AS INT)) || LPAD(CAST(MOD(X, 100000) AS VARCHAR), 5, '0'), 'RL-' || LPAD(CAST(MOD(X, $1) AS VARCHAR), 6, '0'), 'Automovil', 2020, 1500000, NULL, NULL FROM SYSTEM_RANGE(0, $2)", polRel, vehRel - 1);
        ejecutar("INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, fecha_efectiva, valor_devolucion, estado) SELECT 'T' || LPAD(CAST(X AS VARCHAR), 9, '0'), 'P' || LPAD(CAST(MOD(X, $1) AS VARCHAR), 5, '0'), DATEADD('YEAR', -CAST(X / $2 AS INT), DATE '2026-01-01'), 'SOLICITUD_TOMADOR', DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2026-01-01'), DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2026-01-01'), 1000000, 'CALCULADA' FROM SYSTEM_RANGE(0, $3)", vehFlota, vehFlota, canFlota - 1);
        ejecutar("INSERT INTO cancelacion (id, placa, vigencia_desde, motivo, fecha_solicitud, fecha_efectiva, valor_devolucion, estado) SELECT 'F' || LPAD(CAST(X AS VARCHAR), 9, '0'), CHAR(66 + CAST(MOD(X, $1) / 100000 AS INT)) || LPAD(CAST(MOD(MOD(X, $2), 100000) AS VARCHAR), 5, '0'), DATEADD('YEAR', -CAST(X / $3 AS INT), DATE '2026-01-01'), 'SOLICITUD_TOMADOR', DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2016-01-01'), DATEADD('DAY', CAST(MOD(X, 365) AS INT), DATE '2016-01-01'), 500000, 'PAGADA' FROM SYSTEM_RANGE(0, $4)", vehRel, vehRel, vehRel, relleno - 1);
        System.out.printf("PERFIL carga: total=%d t=%d ms%n", TOTAL, (System.nanoTime() - inicio) / 1_000_000);
    }

    private void ejecutar(String sql, Object... p) {
        DatabaseClient.GenericExecuteSpec s = db.sql(sql);
        for (int i = 0; i < p.length; i++) {
            s = s.bind(i, p[i]);
        }
        s.fetch().rowsUpdated().block();
    }
}
