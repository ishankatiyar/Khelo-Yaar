package com.kheloyaar.battle.admin.controller;

import java.time.Instant;
import java.util.stream.Collectors;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Field-level validation messages for the admin API (the game API keeps its own generic messages). */
@RestControllerAdvice(basePackages = "com.kheloyaar.battle.admin")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AdminApiErrors {
    public record Error(String code, String message, Instant timestamp) {}

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Error> invalid(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream().map(f -> f.getField() + " " + f.getDefaultMessage()).sorted().collect(Collectors.joining("; "));
        return ResponseEntity.badRequest().body(new Error("INVALID_INPUT", detail.isEmpty() ? "The request is invalid." : "Check: " + detail + ".", Instant.now()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, IllegalArgumentException.class})
    ResponseEntity<Error> unreadable(Exception e) {
        return ResponseEntity.badRequest().body(new Error("INVALID_INPUT", "The request contains a malformed or unsupported value.", Instant.now()));
    }
}

/** Unknown routes and methods under the admin API return 404/405 (never a 500), e.g. there is no registration route. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class AdminRoutingErrors {
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ResponseEntity<AdminApiErrors.Error> missing(Exception e) {
        return ResponseEntity.status(404).body(new AdminApiErrors.Error("NOT_FOUND", "Not found.", Instant.now()));
    }
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<AdminApiErrors.Error> method(Exception e) {
        return ResponseEntity.status(405).body(new AdminApiErrors.Error("METHOD_NOT_ALLOWED", "This operation is not supported.", Instant.now()));
    }
}
