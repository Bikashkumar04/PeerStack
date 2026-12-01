package com.peerstack.chat;

import com.peerstack.identity.SessionService;
import java.security.Principal;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.WebUtils;

@Configuration
@EnableWebSocket
class ChatSocketConfig implements WebSocketConfigurer {
    private final ChatSocket sockets;
    private final SessionService sessions;
    private final ChatService chat;
    private final String origin;

    ChatSocketConfig(ChatSocket sockets, SessionService sessions, ChatService chat,
            @Value("${peerstack.frontend-url}") String frontendUrl) {
        this.sockets = sockets;
        this.sessions = sessions;
        this.chat = chat;
        origin = frontendUrl.replaceFirst("/+$", "");
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(sockets, "/chat/live").setAllowedOrigins(origin)
                .addInterceptors(new HandshakeInterceptor() {
                    @Override
                    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                            WebSocketHandler handler, Map<String, Object> attributes) {
                        if (!origin.equals(request.getHeaders().getOrigin())) {
                            response.setStatusCode(HttpStatus.FORBIDDEN);
                            return false;
                        }

                        var servlet = ((ServletServerHttpRequest) request).getServletRequest();
                        var cookie = WebUtils.getCookie(servlet, "token");
                        UUID actor = cookie == null ? null : sessions.authenticate(cookie.getValue());
                        Principal principal = request.getPrincipal();
                        if (actor == null || principal == null || !actor.toString().equals(principal.getName())) {
                            response.setStatusCode(HttpStatus.UNAUTHORIZED);
                            return false;
                        }

                        UUID connection;
                        try {
                            connection = UUID.fromString(servlet.getParameter("connection"));
                        } catch (IllegalArgumentException | NullPointerException error) {
                            response.setStatusCode(HttpStatus.BAD_REQUEST);
                            return false;
                        }
                        if (!chat.canAccess(actor, connection)) {
                            response.setStatusCode(HttpStatus.NOT_FOUND);
                            return false;
                        }

                        attributes.put(ChatSocket.SUBSCRIPTION,
                                new ChatSocket.Subscription(actor, connection, cookie.getValue()));
                        return true;
                    }

                    @Override
                    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                            WebSocketHandler handler, Exception error) {}
                });
    }
}
