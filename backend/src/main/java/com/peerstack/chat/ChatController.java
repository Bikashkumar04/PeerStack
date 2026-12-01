package com.peerstack.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/chat/{connection}")
class ChatController {
    record Send(@NotNull UUID clientId, @NotBlank @Size(max = 2000) String body) {}
    record Read(@NotNull String messageId) {}

    private final ChatService chat;

    ChatController(ChatService chat) {
        this.chat = chat;
    }

    @GetMapping("/messages")
    ResponseEntity<ChatService.History> history(@AuthenticationPrincipal UUID actor,
            @PathVariable UUID connection, @RequestParam(required = false) Long before,
            @RequestParam(required = false) Long after) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(chat.history(actor, connection, before, after));
    }

    @PostMapping("/messages")
    ChatService.Message send(@AuthenticationPrincipal UUID actor, @PathVariable UUID connection,
            @Valid @RequestBody Send send) {
        return chat.send(actor, connection, send.clientId(), send.body());
    }

    @PutMapping("/read")
    Map<String, String> markRead(@AuthenticationPrincipal UUID actor, @PathVariable UUID connection,
            @Valid @RequestBody Read read) {
        long id;
        try {
            id = Long.parseLong(read.messageId());
        } catch (NumberFormatException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid message ID.");
        }
        return Map.of("myReadThrough", chat.markRead(actor, connection, id));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidInput() {
        return Map.of("message", "Invalid chat request.");
    }
}
