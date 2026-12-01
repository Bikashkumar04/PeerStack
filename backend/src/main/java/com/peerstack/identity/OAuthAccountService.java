package com.peerstack.identity;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OAuthAccountService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;

    public OAuthAccountService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID findOrCreate(String provider, String subject, String email) {
        // Serialize callbacks for this identity so simultaneous sign-ins create one account.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", provider + ":" + subject);
        var existing = jdbc.queryForList(
                "select user_id from peerstack.oauth_accounts where provider=? and subject=?",
                UUID.class, provider, subject);
        if (!existing.isEmpty()) return existing.getFirst();
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A verified provider email is required");
        }
        String normalized = AccountService.normalize(email);
        if (users.findByEmail(normalized).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sign in with your existing account");
        }
        var user = users.saveAndFlush(new User(normalized, null, true));
        jdbc.update("insert into peerstack.oauth_accounts(provider,subject,user_id) values (?,?,?)",
                provider, subject, user.getId());
        return user.getId();
    }
}
