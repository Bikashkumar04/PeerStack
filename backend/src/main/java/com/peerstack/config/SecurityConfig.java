package com.peerstack.config;

import com.peerstack.identity.SessionFilter;
import com.peerstack.identity.AuthRateLimitFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import com.peerstack.identity.SessionService;
import com.peerstack.identity.OAuthSuccessHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionService sessions, JdbcTemplate jdbc,
            ObjectProvider<ClientRegistrationRepository> registrations, OAuthSuccessHandler oauthSuccess) throws Exception {
        http.securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()));
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED));
        http.csrf(csrf -> csrf.csrfTokenRepository(new CookieCsrfTokenRepository()));
        http.requestCache(cache -> cache.disable());
        http.formLogin(form -> form.disable());
        http.httpBasic(basic -> basic.disable());
        http.logout(logout -> logout.disable());
        http.addFilterBefore(new AuthRateLimitFilter(jdbc), UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(new SessionFilter(sessions), UsernamePasswordAuthenticationFilter.class);
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/actuator/health", "/actuator/health/**", "/auth/csrf",
                        "/auth/register", "/auth/login", "/auth/logout", "/auth/verification", "/auth/verify",
                        "/auth/forgot-password", "/auth/reset-password", "/oauth2/**", "/login/oauth2/**").permitAll()
                .requestMatchers("/auth/me", "/profiles/me", "/profiles/me/avatar").authenticated()
                .requestMatchers("/connections", "/connections/**").authenticated()
                .requestMatchers("/discovery/**").authenticated()
                .requestMatchers("/chat/**").authenticated()
                .anyRequest().denyAll());
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, exception) -> {
                    response.setStatus(401);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"message\":\"Please sign in\"}");
                })
                .accessDeniedHandler((request, response, exception) -> {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"message\":\"Request denied. Refresh the page and try again.\"}");
                }));
        if (registrations.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth.successHandler(oauthSuccess)
                    .failureHandler((request, response, exception) -> response.sendRedirect(
                            oauthSuccess.getFrontendUrl() + "/?authError=oauth")));
        }
        return http.build();
    }
}
