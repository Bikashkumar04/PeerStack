package com.peerstack;

import com.peerstack.identity.*;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
    @Autowired SessionService sessions;
    @Autowired OAuthAccountService oauth;
    @Autowired UserRepository users;
    @MockitoBean JavaMailSender mail;

    private String latestToken() {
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
    void mailFailureRollsBackRegistration() {
        String email = UUID.randomUUID() + "@example.test";
        doThrow(new org.springframework.mail.MailSendException("Fixture unavailable"))
                .when(mail).send(any(SimpleMailMessage.class));
        assertThatThrownBy(() -> accounts.register(email, "LongFixturePassword123!"))
                .isInstanceOf(org.springframework.mail.MailException.class);
        assertThat(users.findByEmail(email)).isEmpty();
    }
}
