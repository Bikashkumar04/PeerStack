package com.peerstack.identity;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SessionService {
    private final JdbcTemplate jdbc;
    private final byte[] key;

    public SessionService(JdbcTemplate jdbc, @Value("${peerstack.jwt-secret}") String secret) {
        this.jdbc = jdbc;
        this.key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) throw new IllegalArgumentException("JWT_SECRET needs at least 32 bytes");
    }

    public String create(UUID userId) {
        var sessionId = UUID.randomUUID();
        var expiry = Instant.now().plus(7, ChronoUnit.DAYS);
        var claims = new JWTClaimsSet.Builder().issuer("peerstack").audience("peerstack-web")
                .subject(userId.toString()).jwtID(sessionId.toString())
                .issueTime(new Date()).expirationTime(Date.from(expiry)).build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            token.sign(new MACSigner(key));
        } catch (JOSEException exception) {
            throw new IllegalStateException("Unable to issue session", exception);
        }
        jdbc.update("insert into peerstack.sessions(id,user_id,expires_at) values (?,?,?)",
                sessionId, userId, java.sql.Timestamp.from(expiry));
        return token.serialize();
    }

    public UUID authenticate(String encoded) {
        try {
            var token = SignedJWT.parse(encoded);
            if (!JWSAlgorithm.HS256.equals(token.getHeader().getAlgorithm())
                    || !token.verify(new MACVerifier(key))) return null;
            var claims = token.getJWTClaimsSet();
            if (!"peerstack".equals(claims.getIssuer()) || !claims.getAudience().contains("peerstack-web")
                    || claims.getExpirationTime() == null || !claims.getExpirationTime().after(new Date())) return null;
            var id = UUID.fromString(claims.getSubject());
            var count = jdbc.queryForObject(
                    "select count(*) from peerstack.sessions where id=? and user_id=? and expires_at > now()",
                    Integer.class, UUID.fromString(claims.getJWTID()), id);
            return count != null && count == 1 ? id : null;
        } catch (java.text.ParseException | JOSEException | IllegalArgumentException exception) {
            return null;
        }
    }

    public void revoke(String token) {
        if (authenticate(token) == null) return;
        try {
            jdbc.update("delete from peerstack.sessions where id=?",
                    UUID.fromString(SignedJWT.parse(token).getJWTClaimsSet().getJWTID()));
        } catch (java.text.ParseException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
