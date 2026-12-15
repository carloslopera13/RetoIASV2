package co.cordillera.cancelaciones.integracion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Cliente del sistema de transferencias PagosRed ACH.
 */
@Component
public class PagosRedClient {

    private static final Logger log = LoggerFactory.getLogger(PagosRedClient.class);
    private static final int MAX_INTENTOS = 3;

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;

    public PagosRedClient(RestTemplateBuilder builder,
                          @Value("${pagosred.base-url}") String baseUrl,
                          @Value("${pagosred.client-id}") String clientId,
                          @Value("${pagosred.client-secret}") String clientSecret) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(5))
                .setReadTimeout(Duration.ofSeconds(30))
                .build();
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public TransferenciaResponse transferir(TransferenciaRequest solicitud) {
        PagosRedException ultimoError = null;
        for (int intento = 1; intento <= MAX_INTENTOS; intento++) {
            String referencia = nuevaReferencia();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(obtenerToken());
            headers.set("Idempotency-Key", UUID.randomUUID().toString());
            try {
                return restTemplate.exchange(baseUrl + "/v1/transferencias", HttpMethod.POST,
                        new HttpEntity<>(solicitud.conReferencia(referencia), headers),
                        TransferenciaResponse.class).getBody();
            } catch (HttpClientErrorException.Conflict e) {
                throw new PagosRedException("PagosRed rechazó la referencia " + referencia, referencia, e);
            } catch (RestClientException e) {
                ultimoError = new PagosRedException("Falló la transferencia en el intento " + intento, referencia, e);
                log.warn("PagosRed falló en el intento {} de {}: {}", intento, MAX_INTENTOS, e.getMessage());
                esperar(intento);
            }
        }
        throw ultimoError;
    }

    private String nuevaReferencia() {
        return ("DEV" + UUID.randomUUID().toString().replace("-", "")).substring(0, 20);
    }

    @SuppressWarnings("unchecked")
    private String obtenerToken() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setBasicAuth(clientId, clientSecret);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<String, Object> respuesta = restTemplate.postForObject(baseUrl + "/oauth/token",
                new HttpEntity<>(form, headers), Map.class);
        return (String) respuesta.get("access_token");
    }

    private void esperar(int intento) {
        try {
            Thread.sleep(1000L * intento);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
