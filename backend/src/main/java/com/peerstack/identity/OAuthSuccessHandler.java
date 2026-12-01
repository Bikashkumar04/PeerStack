package com.peerstack.identity;

import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class OAuthSuccessHandler implements AuthenticationSuccessHandler {
    private final OAuthAccountService accounts;
    private final SessionService sessions;
    private final AuthController cookies;
    private final org.springframework.beans.factory.ObjectProvider<OAuth2AuthorizedClientService> clients;
    private final String frontendUrl;

    public OAuthSuccessHandler(OAuthAccountService accounts, SessionService sessions, AuthController cookies,
            org.springframework.beans.factory.ObjectProvider<OAuth2AuthorizedClientService> clients,
            @Value("${peerstack.frontend-url}") String frontendUrl) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.cookies = cookies;
        this.clients = clients;
        this.frontendUrl = frontendUrl;
    }

    public String getFrontendUrl() { return frontendUrl; }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        var oauth = (OAuth2AuthenticationToken) authentication;
        String provider = oauth.getAuthorizedClientRegistrationId();
        try {
            Map<String,Object> attributes = oauth.getPrincipal().getAttributes();
            String email;
            String subject;
            if (provider.equals("google")) {
                if (!Boolean.TRUE.equals(attributes.get("email_verified"))) throw new IllegalArgumentException();
                email = (String) attributes.get("email");
                subject = (String) attributes.get("sub");
            } else if (provider.equals("github")) {
                subject = String.valueOf(attributes.get("id"));
                OAuth2AuthorizedClient client = clients.getObject().loadAuthorizedClient(provider, oauth.getName());
                var factory = new org.springframework.http.client.JdkClientHttpRequestFactory();
                factory.setReadTimeout(Duration.ofSeconds(10));
                var emails = RestClient.builder().requestFactory(factory).build().get().uri("https://api.github.com/user/emails")
                        .headers(headers -> headers.setBearerAuth(client.getAccessToken().getTokenValue()))
                        .retrieve().body(new ParameterizedTypeReference<List<Map<String,Object>>>() {});
                email = emails.stream()
                        .filter(item -> Boolean.TRUE.equals(item.get("verified")) && Boolean.TRUE.equals(item.get("primary")))
                        .map(item -> (String) item.get("email")).findFirst().orElseThrow();
            } else {
                throw new IllegalArgumentException("Unsupported provider");
            }
            if (subject == null || subject.isBlank()) throw new IllegalArgumentException();
            var userId = accounts.findOrCreate(provider, subject, email);
            cookies.setCookie(response, sessions.create(userId), Duration.ofDays(7));
            response.sendRedirect(frontendUrl);
        } catch (RuntimeException exception) {
            response.sendRedirect(frontendUrl + "/?authError=oauth");
        } finally {
            clients.getObject().removeAuthorizedClient(provider, oauth.getName());
            var session = request.getSession(false);
            if (session != null) session.invalidate();
        }
    }
}
