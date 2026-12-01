package com.peerstack.identity;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AccountMailDelivery {
    private static final Logger log = LoggerFactory.getLogger(AccountMailDelivery.class);
    private static final int[] RETRY_SECONDS = {30, 120, 300, 900};

    private record Delivery(UUID id, UUID lease, String digest, String recipient, String purpose, int failures) {}

    private final JdbcClient jdbc;
    private final AccountLinks links;
    private final JavaMailSender mail;
    private final String frontendUrl;
    private final String sender;

    AccountMailDelivery(JdbcClient jdbc, AccountLinks links, JavaMailSender mail,
            @Value("${peerstack.frontend-url}") String frontendUrl,
            @Value("${peerstack.mail-from}") String sender) {
        this.jdbc = jdbc;
        this.links = links;
        this.mail = mail;
        this.frontendUrl = frontendUrl.replaceFirst("/+$", "");
        this.sender = sender;
    }

    @Scheduled(initialDelayString = "${peerstack.mail.poll-ms:5000}", fixedDelayString = "${peerstack.mail.poll-ms:5000}")
    public void deliverPending() {
        jdbc.sql("DELETE FROM verification_challenges WHERE expires_at <= now()").update();
        for (int count = 0; count < 10; count++) {
            var next = claim();
            if (next.isEmpty()) return;
            deliver(next.get());
        }
    }

    private Optional<Delivery> claim() {
        UUID lease = UUID.randomUUID();
        return jdbc.sql("""
                WITH candidate AS (
                    SELECT o.id, c.purpose, u.email
                    FROM account_mail_outbox o
                    JOIN verification_challenges c ON c.digest = o.challenge_digest
                    JOIN users u ON u.id = c.user_id
                    WHERE o.next_attempt_at <= now()
                        AND (o.leased_until IS NULL OR o.leased_until <= now())
                        AND c.expires_at > now()
                    ORDER BY o.next_attempt_at, o.id
                    LIMIT 1 FOR UPDATE OF o SKIP LOCKED
                )
                UPDATE account_mail_outbox o
                SET leased_until = now() + interval '2 minutes', lease_id = :lease
                FROM candidate
                WHERE o.id = candidate.id
                RETURNING o.id, o.challenge_digest, candidate.email, candidate.purpose, o.failures
                """).param("lease", lease).query((rs, row) -> new Delivery(
                        rs.getObject("id", UUID.class), lease, rs.getString("challenge_digest"),
                        rs.getString("email"), rs.getString("purpose"), rs.getInt("failures"))).optional();
    }

    private void deliver(Delivery delivery) {
        String token = links.token(delivery.id());
        if (!AccountLinks.digest(token).equals(delivery.digest())) {
            log.warn("Account email link could not be regenerated. Remove the delivery and request a new link.");
            remove(delivery);
            return;
        }
        var message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(delivery.recipient());
        message.setSubject(delivery.purpose().equals("verify")
                ? "Verify your PeerStack email" : "Reset your PeerStack password");
        message.setText("Open this link within one hour of requesting it:\n"
                + frontendUrl + "/?action=" + delivery.purpose() + "&token=" + token);
        try {
            mail.send(message);
            remove(delivery);
        } catch (MailException error) {
            retry(delivery);
        }
    }

    private void retry(Delivery delivery) {
        if (delivery.failures() >= RETRY_SECONDS.length) {
            log.warn("Account email delivery exhausted its retries.");
            remove(delivery);
            return;
        }
        jdbc.sql("""
                UPDATE account_mail_outbox
                SET failures = failures + 1, next_attempt_at = now() + make_interval(secs => :delay),
                    lease_id = NULL, leased_until = NULL
                WHERE id = :id AND lease_id = :lease
                """).param("delay", RETRY_SECONDS[delivery.failures()])
                .param("id", delivery.id()).param("lease", delivery.lease()).update();
    }

    private void remove(Delivery delivery) {
        jdbc.sql("DELETE FROM account_mail_outbox WHERE id = :id AND lease_id = :lease")
                .param("id", delivery.id()).param("lease", delivery.lease()).update();
    }
}
