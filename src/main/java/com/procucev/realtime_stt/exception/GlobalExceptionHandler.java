package com.procucev.realtime_stt.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> onMissingRecord(ResourceNotFoundException ex) {
        return buildPayload(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> onValidationFailure(MethodArgumentNotValidException ex) {
        Map<String, String> invalidFields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(err -> invalidFields.put(err.getField(), err.getDefaultMessage()));
        return buildPayload(HttpStatus.BAD_REQUEST, "Validation failed", invalidFields);
    }

    private ResponseEntity<Map<String, Object>> buildPayload(
            HttpStatus status, String detail, Map<String, String> fieldErrors) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("message", detail);
        if (!fieldErrors.isEmpty()) {
            body.put("fieldErrors", fieldErrors);
        }
        return ResponseEntity.status(status).body(body);
    }
}
