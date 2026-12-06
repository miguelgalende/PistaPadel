package com.miguelgalende.pista_municipal.configuracion;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
class ErroresApi {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> respuesta(ResponseStatusException fallo) {
        return ResponseEntity.status(fallo.getStatusCode()).body(Map.of("message", fallo.getReason()));
    }
}
