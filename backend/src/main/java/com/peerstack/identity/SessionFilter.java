package com.peerstack.identity;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class SessionFilter extends OncePerRequestFilter {
    private final SessionService sessions;

    public SessionFilter(SessionService sessions) { this.sessions = sessions; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (request.getCookies() != null) {
            for (var cookie : request.getCookies()) {
                if (!cookie.getName().equals("token")) continue;
                var id = sessions.authenticate(cookie.getValue());
                if (id != null) {
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(id, null, List.of()));
                }
            }
        }
        chain.doFilter(request, response);
    }
}
