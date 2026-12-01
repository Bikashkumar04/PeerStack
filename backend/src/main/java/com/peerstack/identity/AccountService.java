package com.peerstack.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final String frontendUrl;
    private final String sender;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummyHash = passwords.encode(UUID.randomUUID().toString());

    public AccountService(UserRepository users, JdbcTemplate jdbc, JavaMailSender mail,
                          @Value("${peerstack.frontend-url}") String frontendUrl,
                          @Value("${peerstack.mail-from}") String sender) {
        this.users = users;
        this.jdbc = jdbc;
        this.mail = mail;
        this.frontendUrl = frontendUrl;
        this.sender = sender;
    }

    public static String normalize(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    public static void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a password of 12–72 UTF-8 bytes");
        }
    }

    @Transactional
    public void register(String email, String password) {
        validatePassword(password);
        if (users.findByEmail(normalize(email)).isPresent()) return;
        var user = users.saveAndFlush(new User(normalize(email), passwords.encode(password), false));
        issueChallenge(user, "verify");
    }

    public record SignedIn(User user, String token) {}

    @Transactional
    public SignedIn signIn(String email, String password, SessionService sessions) {
        users.lockByEmail(normalize(email));
        var user = login(email, password);
        return new SignedIn(user, sessions.create(user.getId()));
    }
    public User login(String email, String password) {
        var user = users.findByEmail(normalize(email)).orElse(null);
        var hash = user == null || user.getPasswordHash() == null ? dummyHash : user.getPasswordHash();
        boolean matches = passwords.matches(password, hash);
        if (!matches || user == null || user.getPasswordHash() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        return user;
    }

    @Transactional
    public void requestChallenge(String email, String purpose) {
        users.findByEmail(normalize(email)).ifPresent(found -> {
            var user = users.lockById(found.getId()).orElseThrow();
            if (purpose.equals("verify") && user.isEmailVerified()) return;
            Integer recent = jdbc.queryForObject(
                    "select count(*) from peerstack.verification_challenges where user_id=? and purpose=? and created_at > now() - interval '1 minute'",
                    Integer.class, user.getId(), purpose);
            if (recent != null && recent > 0) return;
            issueChallenge(user, purpose);
        });
    }

    private void issueChallenge(User user, String purpose) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        jdbc.update("delete from peerstack.verification_challenges where user_id=? and purpose=?", user.getId(), purpose);
        jdbc.update("insert into peerstack.verification_challenges(digest,user_id,purpose,expires_at) values (?,?,?,?)",
                digest(token), user.getId(), purpose, java.sql.Timestamp.from(Instant.now().plusSeconds(3600)));
        var message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(user.getEmail());
        message.setSubject(purpose.equals("verify") ? "Verify your PeerStack email" : "Reset your PeerStack password");
        message.setText("Open this link within one hour:\n" + frontendUrl + "/?action=" + purpose + "&token=" + token);
        mail.send(message);
    }

    @Transactional
    public void consumeChallenge(String token, String purpose, String newPassword) {
        if (purpose.equals("reset")) validatePassword(newPassword);
        var ids = jdbc.queryForList(
                "select user_id from peerstack.verification_challenges where digest=? and purpose=?",
                UUID.class, digest(token), purpose);
        if (ids.isEmpty()) throw invalidChallenge();
        var user = users.lockById(ids.getFirst()).orElseThrow();
        int deleted = jdbc.update(
                "delete from peerstack.verification_challenges where digest=? and purpose=? and expires_at > now()",
                digest(token), purpose);
        if (deleted != 1) throw invalidChallenge();
        if (purpose.equals("verify")) {
            user.verifyEmail();
        } else {
            user.changePassword(passwords.encode(newPassword));
            jdbc.update("delete from peerstack.sessions where user_id=?", user.getId());
            jdbc.update("delete from peerstack.verification_challenges where user_id=?", user.getId());
        }
    }

    private ResponseStatusException invalidChallenge() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "This link has expired or has already been used");
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
