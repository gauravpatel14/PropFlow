package com.realestate.crm;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

class ApiError extends RuntimeException {
    final int status;

    ApiError(int status, String message) {
        super(message);
        this.status = status;
    }

    static ApiError bad(String message) { return new ApiError(400, message); }
    static ApiError forbidden() { return new ApiError(403, "You do not have permission for this action."); }
    static ApiError missing() { return new ApiError(404, "Record not found."); }
    static ApiError unauthorized() { return new ApiError(401, "Invalid credentials or expired session."); }
    static ApiError conflict(String message) { return new ApiError(409, message); }
}

@RestControllerAdvice
class ApiErrorHandler {
    @ExceptionHandler(ApiError.class)
    ResponseEntity<Map<String,String>> app(ApiError error) {
        return ResponseEntity.status(error.status).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String,String>> conflict() {
        return app(ApiError.conflict("The record conflicts with existing data or exceeds a field limit."));
    }
}
