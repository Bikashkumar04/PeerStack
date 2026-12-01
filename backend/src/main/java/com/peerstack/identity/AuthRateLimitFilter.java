package com.peerstack.identity;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

public class AuthRateLimitFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;

    public AuthRateLimitFilter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        if (!request.getMethod().equals("POST") || !request.getServletPath().startsWith("/auth/")) {
            chain.doFilter(request, response);
            return;
        }
        String bucket;
        try {
            bucket = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(request.getRemoteAddr().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
        Integer attempts = jdbc.queryForObject("""
                insert into peerstack.auth_rate_limits(bucket, window_start, attempts)
                values (?, now(), 1)
                on conflict (bucket) do update set
                    attempts = case when auth_rate_limits.window_start < now() - interval '1 minute'
                                    then 1 else auth_rate_limits.attempts + 1 end,
                    window_start = case when auth_rate_limits.window_start < now() - interval '1 minute'
                                        then now() else auth_rate_limits.window_start end
                returning attempts
                """, Integer.class, bucket);
        if (attempts != null && attempts > 30) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many attempts. Please wait one minute.\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
