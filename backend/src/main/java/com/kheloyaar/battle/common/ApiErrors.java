package com.kheloyaar.battle.common;

import java.time.Instant;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrors {
    public record Error(String code, String message, Instant timestamp) {}
    @ExceptionHandler(GameException.class)
    ResponseEntity<Error> game(GameException e) { return ResponseEntity.status(e.status).body(new Error(e.code, e.getMessage(), Instant.now())); }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class, IllegalArgumentException.class})
    ResponseEntity<Error> invalid(Exception e) { return ResponseEntity.badRequest().body(new Error("INVALID_INPUT", "Check the supplied name, code, settings, and answer fields.", Instant.now())); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<Error> unexpected(Exception e) {
        LoggerFactory.getLogger(getClass()).error("Unhandled API failure", e);
        return ResponseEntity.internalServerError().body(new Error("SERVER_ERROR", "Something went wrong. Please try again.", Instant.now()));
    }
}
