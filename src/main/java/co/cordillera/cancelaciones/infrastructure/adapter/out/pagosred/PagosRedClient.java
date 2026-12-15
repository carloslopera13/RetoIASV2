package co.cordillera.cancelaciones.infrastructure.adapter.out.pagosred;

import co.cordillera.cancelaciones.application.port.out.PasarelaPagosPort;
import co.cordillera.cancelaciones.application.port.out.ResultadoTransferencia;
import co.cordillera.cancelaciones.application.port.out.SolicitudTransferencia;
import co.cordillera.cancelaciones.application.port.out.TransferenciaConfirmada;
import io.netty.channel.ChannelOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

@Component
public class PagosRedClient implements PasarelaPagosPort {

    private static final Logger log = LoggerFactory.getLogger(PagosRedClient.class);
    private static final Duration MARGEN_EXPIRACION_TOKEN = Duration.ofSeconds(60);
    private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

    private final WebClient webClient;
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    private final Duration timeoutTotal;
    private final Mono<String> token;

    public PagosRedClient(WebClient.Builder builder,
                          @Value("${pagosred.base-url}") String baseUrl,
                          @Value("${pagosred.client-id}") String clientId,
                          @Value("${pagosred.client-secret}") String clientSecret,
                          @Value("${pagosred.timeout-conexion:500ms}") Duration timeoutConexion,
                          @Value("${pagosred.timeout-lectura:1500ms}") Duration timeoutLectura) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) timeoutConexion.toMillis())
                .responseTimeout(timeoutLectura);
        this.webClient = builder.clientConnector(new ReactorClientHttpConnector(httpClient)).build();
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.timeoutTotal = timeoutConexion.plus(timeoutLectura);
        this.token = Mono.defer(this::pedirToken)
                .cache(TokenAcceso::vigencia, error -> Duration.ZERO, () -> Duration.ZERO)
                .map(TokenAcceso::valor);
    }

    @Override
    public Mono<ResultadoTransferencia> transferir(SolicitudTransferencia transferencia) {
        TransferenciaRequest solicitud = TransferenciaRequest.de(transferencia);
        return obtenerToken()
                .flatMap(bearer -> webClient.post().uri(baseUrl + "/v1/transferencias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(h -> h.setBearerAuth(bearer))
                        .bodyValue(solicitud)
                        .exchangeToMono(respuesta -> resultado(respuesta, solicitud.referencia()))
                        .timeout(timeoutTotal))
                .onErrorResume(e -> {
                    log.warn("PagosRed sin respuesta referencia={} ({}): queda EN_PROCESO",
                            solicitud.referencia(), e.getClass().getSimpleName());
                    return Mono.just(ResultadoTransferencia.incierta());
                });
    }

    @Override
    public Mono<TransferenciaConfirmada> buscarPorReferencia(String referencia) {
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/v1/transferencias")
                .queryParam("referencia", referencia).build().encode().toUri();
        return obtenerToken()
                .flatMap(bearer -> webClient.get().uri(uri)
                        .headers(h -> h.setBearerAuth(bearer))
                        .retrieve()
                        .bodyToFlux(TransferenciaResponse.class)
                        .next()
                        .timeout(timeoutTotal))
                .map(TransferenciaResponse::aConfirmada)
                .onErrorMap(e -> !(e instanceof PagosRedException),
                        e -> new PagosRedException("No fue posible consultar la referencia en PagosRed", referencia, e));
    }

    Mono<String> obtenerToken() {
        return token;
    }

    private Mono<ResultadoTransferencia> resultado(ClientResponse respuesta, String referencia) {
        HttpStatus estado = HttpStatus.resolve(respuesta.statusCode().value());
        if (respuesta.statusCode().is2xxSuccessful() || estado == HttpStatus.CONFLICT) {
            return respuesta.bodyToMono(TransferenciaResponse.class)
                    .doOnNext(creada -> log.info("PagosRed POST /v1/transferencias {} referencia={} id_transferencia={}",
                            respuesta.statusCode().value(), referencia, creada.idTransferencia()))
                    .map(creada -> ResultadoTransferencia.confirmada(creada.aConfirmada()))
                    .defaultIfEmpty(ResultadoTransferencia.incierta());
        }
        if (estado == HttpStatus.BAD_REQUEST || estado == HttpStatus.UNAUTHORIZED) {
            log.warn("PagosRed rechazó la transferencia referencia={} estado={}", referencia, respuesta.statusCode().value());
            return respuesta.releaseBody().thenReturn(ResultadoTransferencia.rechazada());
        }
        log.warn("PagosRed respondió {} referencia={}: queda EN_PROCESO", respuesta.statusCode().value(), referencia);
        return respuesta.releaseBody().thenReturn(ResultadoTransferencia.incierta());
    }

    private Mono<TokenAcceso> pedirToken() {
        return webClient.post().uri(baseUrl + "/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .headers(h -> h.setBasicAuth(clientId, clientSecret))
                .body(BodyInserters.fromFormData("grant_type", "client_credentials"))
                .retrieve()
                .bodyToMono(MAPA)
                .timeout(timeoutTotal)
                .onErrorMap(e -> new PagosRedException("No fue posible obtener el token de PagosRed", null, e))
                .filter(cuerpo -> cuerpo.get("access_token") != null)
                .switchIfEmpty(Mono.error(() -> new PagosRedException("PagosRed no devolvió token", null, null)))
                .map(cuerpo -> {
                    long expiraEn = cuerpo.get("expires_in") instanceof Number n ? n.longValue() : 0L;
                    log.info("PagosRed POST /oauth/token 200 expires_in={}", expiraEn);
                    return new TokenAcceso((String) cuerpo.get("access_token"),
                            vigenciaCache(expiraEn));
                });
    }

    private static Duration vigenciaCache(long expiraEnSegundos) {
        Duration vigencia = Duration.ofSeconds(expiraEnSegundos).minus(MARGEN_EXPIRACION_TOKEN);
        return vigencia.isNegative() ? Duration.ZERO : vigencia;
    }

    private record TokenAcceso(String valor, Duration vigencia) {

        @Override
        public String toString() {
            return "TokenAcceso[vigencia=" + vigencia + "]";
        }
    }
}
