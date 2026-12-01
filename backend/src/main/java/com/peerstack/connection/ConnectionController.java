package com.peerstack.connection;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/connections")
class ConnectionController {
    private final ConnectionService service;

    ConnectionController(ConnectionService service) {
        this.service = service;
    }

    record Request(@NotNull UUID recipientId) {}
    record Response(@NotNull ConnectionService.Decision decision) {}

    @GetMapping
    ConnectionService.Result list(@AuthenticationPrincipal UUID actor,
            @RequestParam(defaultValue = "INCOMING") ConnectionService.View view,
            @RequestParam(defaultValue = "0") int page) {
        return service.list(actor, view, page);
    }

    @GetMapping("/preview/{recipient}")
    com.peerstack.profile.Profile.Card preview(@AuthenticationPrincipal UUID actor, @PathVariable UUID recipient) {
        return service.preview(actor, recipient);
    }

    @PostMapping
    ConnectionService.Entry send(@AuthenticationPrincipal UUID actor, @Valid @RequestBody Request request) {
        return service.send(actor, request.recipientId());
    }

    @PatchMapping("/{id}")
    Map<String, String> respond(@AuthenticationPrincipal UUID actor, @PathVariable UUID id,
            @Valid @RequestBody Response response) {
        service.respond(actor, id, response.decision());
        return Map.of("message", response.decision() == ConnectionService.Decision.ACCEPT
                ? "Request accepted." : "Request declined.");
    }

    @DeleteMapping("/{id}")
    Map<String, String> withdraw(@AuthenticationPrincipal UUID actor, @PathVariable UUID id) {
        service.withdraw(actor, id);
        return Map.of("message", "Request withdrawn.");
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidInput() {
        return Map.of("message", "Invalid connection request.");
    }
}
