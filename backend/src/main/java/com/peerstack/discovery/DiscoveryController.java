package com.peerstack.discovery;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/discovery")
class DiscoveryController {
    private final DiscoveryService discovery;

    DiscoveryController(DiscoveryService discovery) {
        this.discovery = discovery;
    }

    @GetMapping("/preferences")
    ResponseEntity<DiscoveryService.Preferences> preferences(@AuthenticationPrincipal UUID user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.preferences(user));
    }

    @PutMapping("/preferences")
    DiscoveryService.Preferences update(@AuthenticationPrincipal UUID user,
            @Valid @RequestBody DiscoveryService.PreferenceUpdate update) {
        return discovery.update(user, update);
    }

    @DeleteMapping("/location")
    DiscoveryService.Preferences clearLocation(@AuthenticationPrincipal UUID user) {
        return discovery.clearLocation(user);
    }

    @GetMapping("/recommendations")
    ResponseEntity<List<DiscoveryService.Recommendation>> recommendations(@AuthenticationPrincipal UUID user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.recommendations(user));
    }

    @PutMapping("/ignores/{member}")
    Map<String, String> ignore(@AuthenticationPrincipal UUID user, @PathVariable UUID member) {
        discovery.ignore(user, member);
        return Map.of("message", "Profile hidden from your recommendations.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidInput() {
        return Map.of("message", "Invalid discovery request.");
    }
}
