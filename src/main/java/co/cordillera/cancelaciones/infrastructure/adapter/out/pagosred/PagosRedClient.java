package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.PasarelaPagosPort;
import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cliente del sistema de transferencias PagosRed ACH.
 * Sin reintentos en la petición: la referencia es determinista y la reconciliación se hace con GET ?referencia.
 */
@Component
public class PagosRedClient implements PasarelaPagosPort {

    private static final Logger log = LoggerFactory.getLogger(PagosRedClient.class);
    private static final Duration MARGEN_EXPIRACION_TOKEN = Duration.ofSeconds(60);

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    private final Clock reloj;

    private String tokenVigente;
    private Instant renovarTokenEn = Instant.MIN;

    public PagosRedClient(RestTemplateBuilder builder,
                          @Value("${pagosred.base-url}") String baseUrl,
                          @Value("${pagosred.client-id}") String clientId,
                          @Value("${pagosred.client-secret}") String clientSecret,
                          @Value("${pagosred.timeout-conexion:500ms}") Duration timeoutConexion,
                          @Value("${pagosred.timeout-lectura:1500ms}") Duration timeoutLectura,
                          Clock reloj) {
        this.restTemplate = builder
                .setConnectTimeout(timeoutConexion)
                .setReadTimeout(timeoutLectura)
                .build();
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.reloj = reloj;
    }

    @Override
    public ResultadoTransferencia transferir(SolicitudTransferencia transferencia) {
        TransferenciaRequest solicitud = TransferenciaRequest.de(transferencia);
        try {
            TransferenciaResponse creada = restTemplate.exchange(baseUrl + "/v1/transferencias", HttpMethod.POST,
                    new HttpEntity<>(solicitud, cabecerasJson()), TransferenciaResponse.class).getBody();
            log.info("PagosRed POST /v1/transferencias 201 referencia={} id_transferencia={}",
                    solicitud.referencia(), creada == null ? null : creada.idTransferencia());
            return creada == null ? ResultadoTransferencia.incierta() : ResultadoTransferencia.confirmada(creada.aConfirmada());
        } catch (HttpClientErrorException.Conflict e) {
            TransferenciaResponse existente = e.getResponseBodyAs(TransferenciaResponse.class);
            log.info("PagosRed POST /v1/transferencias 409 referencia={} id_transferencia={}",
                    solicitud.referencia(), existente == null ? null : existente.idTransferencia());
            return existente == null ? ResultadoTransferencia.incierta() : ResultadoTransferencia.confirmada(existente.aConfirmada());
        } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.Unauthorized e) {
            log.warn("PagosRed rechazó la transferencia referencia={} estado={}", solicitud.referencia(), e.getStatusCode().value());
            return ResultadoTransferencia.rechazada();
        } catch (HttpClientErrorException | HttpServerErrorException e) {
            log.warn("PagosRed respondió {} referencia={}: queda EN_PROCESO", e.getStatusCode().value(), solicitud.referencia());
            return ResultadoTransferencia.incierta();
        } catch (RestClientException | PagosRedException e) {
            log.warn("PagosRed sin respuesta referencia={} ({}): queda EN_PROCESO",
                    solicitud.referencia(), e.getClass().getSimpleName());
            return ResultadoTransferencia.incierta();
        }
    }

    /**
     * Consulta las transferencias con la referencia. Lanza PagosRedException si PagosRed no responde.
     */
    @Override
    public Optional<TransferenciaConfirmada> buscarPorReferencia(String referencia) {
        String url = UriComponentsBuilder.fromHttpUrl(baseUrl + "/v1/transferencias")
                .queryParam("referencia", referencia).toUriString();
        try {
            List<TransferenciaResponse> lista = restTemplate.exchange(url, HttpMethod.GET,
                    new HttpEntity<>(cabecerasJson()),
                    new ParameterizedTypeReference<List<TransferenciaResponse>>() { }).getBody();
            return lista == null ? Optional.empty() : lista.stream().findFirst().map(TransferenciaResponse::aConfirmada);
        } catch (RestClientException e) {
            throw new PagosRedException("No fue posible consultar la referencia en PagosRed", referencia, e);
        }
    }

    private HttpHeaders cabecerasJson() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(obtenerToken());
        return headers;
    }

    synchronized String obtenerToken() {
        Instant ahora = reloj.instant();
        if (tokenVigente != null && ahora.isBefore(renovarTokenEn)) {
            return tokenVigente;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setBasicAuth(clientId, clientSecret);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<String, Object> respuesta;
        try {
            respuesta = restTemplate.exchange(baseUrl + "/oauth/token", HttpMethod.POST,
                    new HttpEntity<>(form, headers), new ParameterizedTypeReference<Map<String, Object>>() { }).getBody();
        } catch (RestClientException e) {
            throw new PagosRedException("No fue posible obtener el token de PagosRed", null, e);
        }
        if (respuesta == null || respuesta.get("access_token") == null) {
            throw new PagosRedException("PagosRed no devolvió token", null, null);
        }
        long expiraEn = respuesta.get("expires_in") instanceof Number n ? n.longValue() : 0L;
        tokenVigente = (String) respuesta.get("access_token");
        renovarTokenEn = ahora.plusSeconds(expiraEn).minus(MARGEN_EXPIRACION_TOKEN);
        log.info("PagosRed POST /oauth/token 200 expires_in={}", expiraEn);
        return tokenVigente;
    }
}
