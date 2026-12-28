package com.thang.nihongo_user.gamification;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** Tells the learner why a game or test request was refused: Spring's default error body has no "message". */
@RestControllerAdvice(basePackageClasses = GameExceptionHandler.class)
public class GameExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> status(ResponseStatusException e) {
        var response = ResponseEntity.status(e.getStatusCode());
        return e.getReason() == null ? response.build() : response.body(Map.of("message", e.getReason()));
    }
}
