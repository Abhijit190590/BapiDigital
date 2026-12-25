package com.bapidigital.config;

import org.springframework.http.HttpStatus;

/** An error with a specific HTTP status and a message that is safe to show to the user. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() { return status; }

    /** A text value from a JSON object; numbers, lists and objects are refused instead of failing later. */
    public static String text(java.util.Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v == null || v instanceof String) return (String) v;
        throw new IllegalArgumentException(key + " must be text");
    }

    public static ApiException unauthorized(String m) { return new ApiException(HttpStatus.UNAUTHORIZED, m); }
    public static ApiException forbidden(String m) { return new ApiException(HttpStatus.FORBIDDEN, m); }
    public static ApiException conflict(String m) { return new ApiException(HttpStatus.CONFLICT, m); }
    public static ApiException tooMany(String m) { return new ApiException(HttpStatus.TOO_MANY_REQUESTS, m); }
}
