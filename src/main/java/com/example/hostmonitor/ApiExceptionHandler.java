package com.example.hostmonitor;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MetricsUnavailableException.class)
    public ResponseEntity<Map<String, String>> metricsUnavailable(
            MetricsUnavailableException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(InvalidThresholdException.class)
    public ResponseEntity<Map<String, String>> invalidThreshold(
            InvalidThresholdException exception) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage());
    }

    @ExceptionHandler(InvalidProcessQueryException.class)
    public ResponseEntity<Map<String, String>> invalidProcessQuery(
            InvalidProcessQueryException exception) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(InvalidHistoryQueryException.class)
    public ResponseEntity<Map<String, String>> invalidHistoryQuery(
            InvalidHistoryQueryException exception) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(AlertHistoryUnavailableException.class)
    public ResponseEntity<Map<String, String>> alertHistoryUnavailable(
            AlertHistoryUnavailableException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(ProcessControlException.class)
    public ResponseEntity<Map<String, String>> processControlError(
            ProcessControlException exception) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(exception.status());
        if (exception.status() == HttpStatus.UNAUTHORIZED) {
            response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return response.body(Map.of("detail", exception.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> invalidJson() {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "request body must be valid JSON");
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(Map.of("detail", detail));
    }
}
