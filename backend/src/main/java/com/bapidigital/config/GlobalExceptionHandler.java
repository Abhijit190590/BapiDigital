package com.bapidigital.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Turns service exceptions into JSON errors the frontend can show:
 * IllegalArgumentException -> 400, NoSuchElementException -> 404.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private final com.bapidigital.service.AuditService audit;

    public GlobalExceptionHandler(com.bapidigital.service.AuditService audit) { this.audit = audit; }

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", message(e)));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid request body"));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> api(ApiException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("error", message(e)));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<Map<String, String>> denied(org.springframework.security.access.AccessDeniedException e, jakarta.servlet.http.HttpServletRequest req) {
        audit.warn("ACCESS_DENIED", null, req.getMethod() + " " + req.getRequestURI());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "You do not have permission to do this"));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", message(e)));
    }

    private static String message(Exception e) { return e.getMessage() == null ? "Something is missing or not valid" : e.getMessage(); }

    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<Map<String, String>> duplicate(org.springframework.dao.DuplicateKeyException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "This already exists"));
    }

    @ExceptionHandler(org.springframework.beans.TypeMismatchException.class)
    public ResponseEntity<Map<String, String>> wrongType(org.springframework.beans.TypeMismatchException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "The address contains a value that is not valid"));
    }

    /**
     * Everything else. Without this, a crash or an unknown address was answered with 401 "Please log in",
     * which signed people out of the store and the admin.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> other(Exception e, jakarta.servlet.http.HttpServletRequest req) {
        if (e instanceof org.springframework.web.ErrorResponse r) {
            String text = switch (r.getStatusCode().value()) {
                case 404 -> "Not found";
                case 405 -> "This address does not support that action";
                case 415 -> "Send the data as JSON";
                default -> "Invalid request";
            };
            return ResponseEntity.status(r.getStatusCode()).body(Map.of("error", text));
        }
        logger.error("{} {} failed", req.getMethod(), req.getRequestURI(), e);
        return ResponseEntity.internalServerError().body(Map.of("error", "Something went wrong on our side. Please try again."));
    }
}
