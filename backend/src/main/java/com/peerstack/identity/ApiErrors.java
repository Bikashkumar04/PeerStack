package com.peerstack.identity;

import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.mail.MailException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> applicationError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String,String>> validationError() {
        return ResponseEntity.badRequest().body(Map.of("message", "Check the required fields and their allowed lengths."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String,String>> conflict() {
        return ResponseEntity.status(409).body(Map.of("message", "The account already exists. Please sign in."));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String,String>> uploadTooLarge() {
        return ResponseEntity.status(413).body(Map.of("message", "Choose an image smaller than 5 MB."));
    }

    @ExceptionHandler(MailException.class)
    ResponseEntity<Map<String,String>> mailFailure() {
        return ResponseEntity.status(503).body(Map.of("message", "Email is temporarily unavailable. Please try again."));
    }
}
