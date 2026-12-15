package co.cordillera.cancelaciones.infrastructure.adapter.in.web;

import co.cordillera.cancelaciones.application.port.in.ConsultaSaturadaException;
import co.cordillera.cancelaciones.domain.exception.NoEncontradoException;
import co.cordillera.cancelaciones.domain.exception.ReglaNegocioException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebInputException;

import java.util.Map;

@RestControllerAdvice
public class ManejadorErrores {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);
    private static final String CLAVE_ERROR = "error";

    @ExceptionHandler(NoEncontradoException.class)
    public ResponseEntity<Map<String, String>> noEncontrado(NoEncontradoException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(CLAVE_ERROR, e.getMessage()));
    }

    @ExceptionHandler(ReglaNegocioException.class)
    public ResponseEntity<Map<String, String>> reglaNegocio(ReglaNegocioException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of(CLAVE_ERROR, e.getMessage()));
    }

    @ExceptionHandler(ConsultaSaturadaException.class)
    public ResponseEntity<Map<String, String>> consultaSaturada(ConsultaSaturadaException e) {
        log.warn("Consulta rechazada: límite de consultas concurrentes alcanzado");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(Map.of(CLAVE_ERROR, e.getMessage()));
    }

    @ExceptionHandler({ServerWebInputException.class, HandlerMethodValidationException.class})
    public ResponseEntity<Map<String, String>> invalido(Exception e) {
        return ResponseEntity.badRequest().body(Map.of(CLAVE_ERROR, "Cuerpo o parámetros inválidos"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> estadoHttp(ResponseStatusException e) {
        HttpStatus estado = HttpStatus.resolve(e.getStatusCode().value());
        String mensaje = estado == null ? "Error" : estado.getReasonPhrase();
        return ResponseEntity.status(e.getStatusCode()).body(Map.of(CLAVE_ERROR, mensaje));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> general(Exception e) {
        log.error("Error no previsto", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(CLAVE_ERROR, "Error interno"));
    }
}
