package com.peerstack.identity;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private final AccountService accounts;
    private final SessionService sessions;
    private final UserRepository users;
    private final boolean secureCookie;

    public AuthController(AccountService accounts, SessionService sessions, UserRepository users,
                          @Value("${peerstack.secure-cookie:true}") boolean secureCookie) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.users = users;
        this.secureCookie = secureCookie;
    }

    public record Credentials(@NotBlank @Email @Size(max=254) String email,
                              @NotBlank @Size(max=72) String password) {}
    public record EmailRequest(@NotBlank @Email @Size(max=254) String email) {}
    public record ChallengeRequest(@NotBlank @Size(max=64) String token, @Size(max=72) String password) {}
    public record AccountView(UUID id, String email, boolean emailVerified) {
        static AccountView of(User user) {
            return new AccountView(user.getId(), user.getEmail(), user.isEmailVerified());
        }
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/register")
    public Map<String, String> register(@Valid @RequestBody Credentials input) {
        accounts.register(input.email(), input.password());
        return Map.of("message", "Check your email to continue. If you already have an account, sign in.");
    }

    @PostMapping("/login")
    public AccountView login(@Valid @RequestBody Credentials input, HttpServletResponse response) {
        var signedIn = accounts.signIn(input.email(), input.password(), sessions);
        setCookie(response, signedIn.token(), Duration.ofDays(7));
        return AccountView.of(signedIn.user());
    }

    @GetMapping("/me")
    public AccountView me(Authentication authentication) {
        return AccountView.of(users.findById((UUID) authentication.getPrincipal()).orElseThrow());
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@CookieValue(name="token", defaultValue="") String token,
                                      HttpServletResponse response) {
        sessions.revoke(token);
        setCookie(response, "", Duration.ZERO);
        return Map.of("message", "Signed out");
    }

    @PostMapping("/verification")
    public Map<String, String> verification(@Valid @RequestBody EmailRequest input) {
        accounts.requestChallenge(input.email(), "verify");
        return Map.of("message", "If verification is needed, an email will arrive shortly.");
    }

    @PostMapping("/verify")
    public Map<String, String> verify(@Valid @RequestBody ChallengeRequest input) {
        accounts.consumeChallenge(input.token(), "verify", null);
        return Map.of("message", "Email verified. You can sign in.");
    }

    @PostMapping("/forgot-password")
    public Map<String, String> forgot(@Valid @RequestBody EmailRequest input) {
        accounts.requestChallenge(input.email(), "reset");
        return Map.of("message", "If an account exists, a reset link will arrive shortly.");
    }

    @PostMapping("/reset-password")
    public Map<String, String> reset(@Valid @RequestBody ChallengeRequest input) {
        accounts.consumeChallenge(input.token(), "reset", input.password());
        return Map.of("message", "Password updated. Sign in with your new password.");
    }

    public void setCookie(HttpServletResponse response, String token, Duration duration) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("token", token)
                .httpOnly(true).secure(secureCookie).sameSite("Lax").path("/api")
                .maxAge(duration).build().toString());
    }
}
