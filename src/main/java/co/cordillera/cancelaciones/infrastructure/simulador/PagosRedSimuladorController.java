package co.cordillera.cancelaciones.infrastructure.simulador;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulador local de PagosRed ACH que reproduce el contrato de la sección 4.2 (solo perfil local).
 * Modos para probar fallas, según el prefijo de la referencia (la transferencia SÍ se registra antes de fallar):
 * - "T504": responde 504 Gateway Timeout.
 * - "TLEN": tarda 3 s en responder 201 (más que el timeout de lectura del cliente).
 */
@RestController
@Profile("local")
@RequestMapping("/simulador/pagosred")
public class PagosRedSimuladorController {

    static final int MAX_TOKENS_POR_MINUTO = 10;
    static final String PREFIJO_504 = "T504";
    static final String PREFIJO_LENTA = "TLEN";
    private static final long VENTANA_MS = 60_000;
    private static final int MAX_REFERENCIA = 20;
    private static final long LATENCIA_LENTA_MS = 3_000;

    private final Map<String, Map<String, Object>> transferenciasPorReferencia = new ConcurrentHashMap<>();
    private final AtomicLong consecutivo = new AtomicLong(5_120_000);
    private final Deque<Long> solicitudesToken = new ArrayDeque<>();

    @PostMapping(value = "/oauth/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Map<String, Object>> token() {
        if (!registrarSolicitudToken(System.currentTimeMillis())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "60")
                    .body(Map.of("error", "rate_limit"));
        }
        return ResponseEntity.ok(Map.of("access_token", UUID.randomUUID().toString(), "token_type", "Bearer",
                "expires_in", 1800));
    }

    @PostMapping("/v1/transferencias")
    public Mono<ResponseEntity<Map<String, Object>>> transferir(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorizacion,
            @RequestBody(required = false) Map<String, Object> cuerpo) {
        if (!conBearer(autorizacion)) {
            return Mono.just(ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
        }
        if (!cuerpoValido(cuerpo)) {
            return Mono.just(ResponseEntity.badRequest().body(Map.of("error", "cuerpo invalido")));
        }
        String referencia = (String) cuerpo.get("referencia");
        Map<String, Object> nueva = new LinkedHashMap<>();
        nueva.put("id_transferencia", "TR-" + consecutivo.incrementAndGet());
        nueva.put("referencia", referencia);
        nueva.put("estado", "EN_PROCESO");
        nueva.put("valor", cuerpo.get("valor"));
        Map<String, Object> existente = transferenciasPorReferencia.putIfAbsent(referencia, Map.copyOf(nueva));
        if (existente != null) {
            return Mono.just(ResponseEntity.status(HttpStatus.CONFLICT).body(existente));
        }
        if (referencia.startsWith(PREFIJO_504)) {
            return Mono.just(ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build());
        }
        if (referencia.startsWith(PREFIJO_LENTA)) {
            return Mono.delay(Duration.ofMillis(LATENCIA_LENTA_MS)).thenReturn(ResponseEntity.status(HttpStatus.CREATED).body(nueva));
        }
        return Mono.just(ResponseEntity.status(HttpStatus.CREATED).body(nueva));
    }

    @GetMapping("/v1/transferencias")
    public ResponseEntity<List<Map<String, Object>>> consultar(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorizacion,
            @RequestParam String referencia) {
        if (!conBearer(autorizacion)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Map<String, Object> transferencia = transferenciasPorReferencia.get(referencia);
        return ResponseEntity.ok(transferencia == null ? List.of() : List.of(transferencia));
    }

    public synchronized void reiniciar() {
        transferenciasPorReferencia.clear();
        solicitudesToken.clear();
    }

    public int transferenciasRegistradas(String referencia) {
        return transferenciasPorReferencia.containsKey(referencia) ? 1 : 0;
    }

    public synchronized int solicitudesTokenUltimoMinuto() {
        return solicitudesToken.size();
    }

    private synchronized boolean registrarSolicitudToken(long ahora) {
        while (!solicitudesToken.isEmpty() && ahora - solicitudesToken.peekFirst() >= VENTANA_MS) {
            solicitudesToken.pollFirst();
        }
        if (solicitudesToken.size() >= MAX_TOKENS_POR_MINUTO) {
            return false;
        }
        solicitudesToken.addLast(ahora);
        return true;
    }

    private static boolean conBearer(String autorizacion) {
        return autorizacion != null && autorizacion.startsWith("Bearer ") && autorizacion.length() > "Bearer ".length();
    }

    private static boolean cuerpoValido(Map<String, Object> cuerpo) {
        if (cuerpo == null) {
            return false;
        }
        return cuerpo.get("referencia") instanceof String referencia
                && !referencia.isBlank() && referencia.length() <= MAX_REFERENCIA
                && cuerpo.get("beneficiario") instanceof Map<?, ?> beneficiario
                && beneficiario.get("tipo_documento") != null && beneficiario.get("numero_documento") != null
                && cuerpo.get("cuenta") instanceof Map<?, ?> cuenta && cuenta.get("numero") != null
                && cuerpo.get("valor") instanceof Number valor && valor.longValue() > 0;
    }
}
