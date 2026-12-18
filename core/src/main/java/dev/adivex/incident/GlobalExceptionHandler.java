package dev.adivex.incident;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(
            ResponseStatusException exception) {

        return ResponseEntity
                .status(exception.getStatusCode())
                .headers(exception.getHeaders())
                .body(Map.of(
                        "error",
                        exception.getReason() == null
                                ? "Request failed"
                                : exception.getReason()
                ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleInvalidInput(
            IllegalArgumentException exception) {

        return Map.of("error", exception.getMessage());
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
public ResponseEntity<Map<String, String>> handleDatabaseConflict(
        DataIntegrityViolationException exception) {

    if (!IncidentConstraints.isDuplicateActiveIncident(exception)) {
        throw exception;
    }

    return ResponseEntity
            .status(HttpStatus.CONFLICT)
            .body(Map.of(
                    "error",
                    "An active incident already exists for this service and failure type"
            ));
}
}