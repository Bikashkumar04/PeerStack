package com.peerstack.identity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final AccountLinks links;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummyHash = passwords.encode(UUID.randomUUID().toString());

    AccountService(UserRepository users, JdbcTemplate jdbc, AccountLinks links) {
        this.users = users;
        this.jdbc = jdbc;
        this.links = links;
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
        boolean matches = password.getBytes(StandardCharsets.UTF_8).length <= 72 && passwords.matches(password, hash);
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
        UUID deliveryId = UUID.randomUUID();
        String digest = AccountLinks.digest(links.token(deliveryId));
        jdbc.update("delete from peerstack.verification_challenges where user_id=? and purpose=?", user.getId(), purpose);
        jdbc.update("insert into peerstack.verification_challenges(digest,user_id,purpose,expires_at) values (?,?,?,?)",
                digest, user.getId(), purpose, java.sql.Timestamp.from(Instant.now().plusSeconds(3600)));
        jdbc.update("insert into peerstack.account_mail_outbox(id,challenge_digest) values (?,?)", deliveryId, digest);
    }

    @Transactional
    public void consumeChallenge(String token, String purpose, String newPassword) {
        if (purpose.equals("reset")) validatePassword(newPassword);
        var ids = jdbc.queryForList(
                "select user_id from peerstack.verification_challenges where digest=? and purpose=?",
                UUID.class, AccountLinks.digest(token), purpose);
        if (ids.isEmpty()) throw invalidChallenge();
        var user = users.lockById(ids.getFirst()).orElseThrow();
        int deleted = jdbc.update(
                "delete from peerstack.verification_challenges where digest=? and purpose=? and expires_at > now()",
                AccountLinks.digest(token), purpose);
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
}
