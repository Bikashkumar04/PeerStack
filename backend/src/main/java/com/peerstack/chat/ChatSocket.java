package com.peerstack.chat;

import com.peerstack.identity.SessionService;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
class ChatSocket extends TextWebSocketHandler {
    static final String SUBSCRIPTION = "chatSubscription";
    private static final TextMessage SYNC = new TextMessage("{\"type\":\"sync\"}");

    static final class Subscription {
        private final UUID actor;
        private final UUID connection;
        private final String token;

        Subscription(UUID actor, UUID connection, String token) {
            this.actor = actor;
            this.connection = connection;
            this.token = token;
        }
    }

    private record Client(Subscription subscription, WebSocketSession socket) {}

    private final Map<String, Client> clients = new HashMap<>();
    private final SessionService sessions;
    private final ChatService chat;

    ChatSocket(SessionService sessions, ChatService chat) {
        this.sessions = sessions;
        this.chat = chat;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        var subscription = (Subscription) session.getAttributes().get(SUBSCRIPTION);
        if (subscription == null) {
            close(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        session.setTextMessageSizeLimit(1024);
        var safeSession = new ConcurrentWebSocketSessionDecorator(session, 3000, 4096);
        if (!register(new Client(subscription, safeSession))) {
            close(session, CloseStatus.POLICY_VIOLATION);
        }
    }

    private synchronized boolean register(Client client) {
        long count = clients.values().stream()
                .filter(open -> open.subscription().actor.equals(client.subscription().actor)).count();
        if (count >= 8) return false;
        clients.put(client.socket().getId(), client);
        return true;
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        forget(session.getId());
        close(session, CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) {
        forget(session.getId());
        close(session, CloseStatus.SERVER_ERROR);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        forget(session.getId());
    }

    @TransactionalEventListener
    public void afterCommit(ChatService.Changed change) {
        snapshot().stream().filter(client -> client.subscription().connection.equals(change.connectionId()))
                .forEach(this::notifyClient);
    }

    @Scheduled(fixedDelay = 20000)
    public void heartbeat() {
        // Refresh idle authorization and recover any missed signals without replaying socket frames.
        snapshot().forEach(this::notifyClient);
    }

    private void notifyClient(Client client) {
        var subscription = client.subscription();
        var socket = client.socket();
        try {
            if (!socket.isOpen() || !subscription.actor.equals(sessions.authenticate(subscription.token))
                    || !chat.canAccess(subscription.actor, subscription.connection)) {
                forget(socket.getId());
                close(socket, CloseStatus.POLICY_VIOLATION);
                return;
            }
            socket.sendMessage(SYNC);
        } catch (IOException | RuntimeException error) {
            forget(socket.getId());
            close(socket, CloseStatus.SERVER_ERROR);
        }
    }

    private synchronized List<Client> snapshot() {
        return List.copyOf(clients.values());
    }

    private synchronized void forget(String id) {
        clients.remove(id);
    }

    private static void close(WebSocketSession socket, CloseStatus status) {
        try {
            if (socket.isOpen()) socket.close(status);
        } catch (IOException ignored) {
            // The client can already have disconnected.
        }
    }
}
