package com.peerstack;

import com.peerstack.identity.*;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityTest {
    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired AccountMailDelivery delivery;
    @Autowired JdbcClient jdbc;
    @Autowired SessionService sessions;
    @Autowired OAuthAccountService oauth;
    @Autowired UserRepository users;
    @MockitoBean JavaMailSender mail;

    private String latestToken() {
        delivery.deliverPending();
        var captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(captor.capture());
        String text = captor.getValue().getText();
        return text.substring(text.indexOf("&token=") + 7);
    }

    @Test
    void accountLifecycleUsesSingleUseChallengesAndRevocableCookies() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = "LongFixturePassword123!";
        accounts.register(email, password);
        String verification = latestToken();
        accounts.consumeChallenge(verification, "verify", null);
        assertThatThrownBy(() -> accounts.consumeChallenge(verification, "verify", null))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        var response = mvc.perform(post("/auth/login").with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist()).andReturn().getResponse();
        var cookie = response.getCookie("token");
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        mvc.perform(get("/auth/me").cookie(cookie)).andExpect(status().isOk());
        accounts.requestChallenge(email, "reset");
        String reset = latestToken();
        accounts.consumeChallenge(reset, "reset", "ReplacementPassword456!");
        mvc.perform(get("/auth/me").cookie(cookie)).andExpect(status().isUnauthorized());
        assertThatThrownBy(() -> accounts.consumeChallenge(reset, "reset", "ReplacementPassword456!"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        var user = accounts.login(email, "ReplacementPassword456!");
        String token = sessions.create(user.getId());
        mvc.perform(post("/auth/logout").cookie(new Cookie("token", token)).with(csrf()))
                .andExpect(status().isOk());
        assertThat(sessions.authenticate(token)).isNull();
    }

    @Test
    void browserMutationsRequireCsrfAndAnonymousSessionIsRejected() throws Exception {
        mvc.perform(post("/auth/login").contentType("application/json")
                .content("{\"email\":\"nobody@example.test\",\"password\":\"wrong\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
    }

    @Test
    void oauthIdentityIsStableAndEmailCollisionRequiresExistingLogin() {
        String subject = UUID.randomUUID().toString();
        String email = UUID.randomUUID() + "@example.test";
        UUID id = oauth.findOrCreate("google", subject, email);
        assertThat(oauth.findOrCreate("google", subject, email)).isEqualTo(id);
        assertThat(users.findById(id).orElseThrow().isEmailVerified()).isTrue();
        assertThatThrownBy(() -> oauth.findOrCreate("github", UUID.randomUUID().toString(), email))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    @org.springframework.test.annotation.DirtiesContext(methodMode = org.springframework.test.annotation.DirtiesContext.MethodMode.BEFORE_METHOD)
    void browserCanUseTheIssuedCsrfCookieAndHeader() throws Exception {
        var issued = mvc.perform(get("/auth/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        var data = new com.fasterxml.jackson.databind.ObjectMapper().readTree(issued.getContentAsString());
        mvc.perform(post("/auth/forgot-password").cookie(issued.getCookies())
                .header(data.get("headerName").asText(), data.get("token").asText())
                .contentType("application/json").content("{\"email\":\"unknown@example.test\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void repeatedAuthenticationAttemptsAreThrottled() throws Exception {
        for (int attempt = 0; attempt < 30; attempt++) {
            mvc.perform(post("/auth/forgot-password").servletPath("/auth/forgot-password")
                    .with(request -> { request.setRemoteAddr("192.0.2.25"); return request; })
                    .with(csrf()).contentType("application/json")
                    .content("{\"email\":\"unknown@example.test\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/auth/forgot-password").servletPath("/auth/forgot-password")
                .with(request -> { request.setRemoteAddr("192.0.2.25"); return request; })
                .with(csrf()).contentType("application/json")
                .content("{\"email\":\"unknown@example.test\"}"))
                .andExpect(status().isTooManyRequests());
    }
    @Test
    void smtpFailureLeavesTheAccountAndRetriesTheSameLink() {
        String email = UUID.randomUUID() + "@example.test";
        accounts.register(email, "LongFixturePassword123!");
        verifyNoInteractions(mail);
        doThrow(new MailSendException("Fixture unavailable")).doNothing().when(mail).send(any(SimpleMailMessage.class));

        delivery.deliverPending();
        assertThat(users.findByEmail(email)).isPresent();
        var capture = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(capture.capture());
        String attemptedLink = capture.getValue().getText();
        assertThat(jdbc.sql("select failures from account_mail_outbox").query(Integer.class).single()).isEqualTo(1);
        delivery.deliverPending();
        verifyNoMoreInteractions(mail);

        jdbc.sql("update account_mail_outbox set next_attempt_at = now() - interval '1 second'").update();
        String token = latestToken();
        assertThat(attemptedLink).endsWith(token);
        assertThat(jdbc.sql("select count(*) from account_mail_outbox").query(Integer.class).single()).isZero();
        accounts.consumeChallenge(token, "verify", null);
        assertThat(users.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    void emailWorkersDoNotClaimTheSameJob() throws Exception {
        accounts.register(UUID.randomUUID() + "@example.test", "LongFixturePassword123!");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return null;
        }).when(mail).send(any(SimpleMailMessage.class));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(delivery::deliverPending);
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                executor.submit(delivery::deliverPending).get(5, TimeUnit.SECONDS);
                verify(mail).send(any(SimpleMailMessage.class));
            } finally {
                release.countDown();
            }
            first.get(5, TimeUnit.SECONDS);
        }
        assertThat(jdbc.sql("select count(*) from account_mail_outbox").query(Integer.class).single()).isZero();
    }

    @Test
    void expiredChallengesAreRemovedWithoutSendingTheirEmail() {
        String email = UUID.randomUUID() + "@example.test";
        accounts.register(email, "LongFixturePassword123!");
        UUID id = users.findByEmail(email).orElseThrow().getId();
        jdbc.sql("update verification_challenges set expires_at = now() - interval '1 second' where user_id = :id")
                .param("id", id).update();
        delivery.deliverPending();
        verifyNoInteractions(mail);
        assertThat(jdbc.sql("select count(*) from account_mail_outbox").query(Integer.class).single()).isZero();
    }
}
