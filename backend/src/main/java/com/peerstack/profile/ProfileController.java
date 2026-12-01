package com.peerstack.profile;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/profiles/me")
public class ProfileController {
    private final ProfileService profiles;
    private final AvatarService avatars;

    public ProfileController(ProfileService profiles, AvatarService avatars) {
        this.profiles = profiles;
        this.avatars = avatars;
    }

    @GetMapping
    Profile.View mine(Authentication authentication) {
        return profiles.mine((UUID) authentication.getPrincipal());
    }

    @PutMapping
    Profile.View update(Authentication authentication, @Valid @RequestBody ProfileDetails details) {
        return profiles.update((UUID) authentication.getPrincipal(), details);
    }

    @PostMapping(value = "/avatar", consumes = "multipart/form-data")
    Profile.View upload(Authentication authentication, @RequestParam("file") MultipartFile file) {
        return avatars.upload((UUID) authentication.getPrincipal(), file);
    }

    @DeleteMapping("/avatar")
    Profile.View remove(Authentication authentication) {
        return avatars.remove((UUID) authentication.getPrincipal());
    }
}
