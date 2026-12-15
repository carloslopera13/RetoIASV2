package co.cordillera.cancelaciones.simulador;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulador local de PagosRed ACH para desarrollo.
 */
@RestController
@RequestMapping("/simulador/pagosred")
public class PagosRedSimuladorController {

    private final Map<String, Map<String, Object>> transferencias = new ConcurrentHashMap<>();
    private final AtomicLong consecutivo = new AtomicLong(5_120_000);

    @PostMapping(value = "/oauth/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Map<String, Object> token() {
        return Map.of("access_token", UUID.randomUUID().toString(), "token_type", "Bearer", "expires_in", 1800);
    }

    @PostMapping("/v1/transferencias")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> transferir(@RequestBody Map<String, Object> cuerpo) {
        String id = "TR-" + consecutivo.incrementAndGet();
        Map<String, Object> transferencia = Map.of(
                "id_transferencia", id,
                "referencia", Objects.toString(cuerpo.get("referencia"), ""),
                "estado", "EN_PROCESO",
                "valor", cuerpo.getOrDefault("valor", 0));
        transferencias.put(id, transferencia);
        return transferencia;
    }

    @GetMapping("/v1/transferencias")
    public List<Map<String, Object>> consultar(@RequestParam String referencia) {
        return transferencias.values().stream()
                .filter(t -> referencia.equals(t.get("referencia")))
                .toList();
    }
}
