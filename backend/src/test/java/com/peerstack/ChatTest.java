package com.peerstack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peerstack.chat.ChatService;
import com.peerstack.connection.ConnectionService;
import com.peerstack.identity.SessionService;
import com.peerstack.identity.User;
import com.peerstack.identity.UserRepository;
import com.peerstack.profile.ProfileDetails;
import com.peerstack.profile.ProfileService;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class ChatTest {
    @LocalServerPort int port;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @Autowired ProfileService profiles;
    @Autowired ConnectionService connections;
    @Autowired ChatService chat;

    private static final String ORIGIN = "http://localhost:5173";
    private record Member(UUID id, String token) {
        Cookie cookie() { return new Cookie("token", token); }
    }

    private Member member(String name, boolean verified) {
        var user = users.save(new User(UUID.randomUUID() + "@example.test", null, verified));
        profiles.update(user.getId(), new ProfileDetails(name, "Engineer", "", "", "", "", "",
                List.of(), List.of(), List.of()));
        return new Member(user.getId(), sessions.create(user.getId()));
    }

    private UUID accepted(Member sender, Member recipient) {
        var connection = connections.send(sender.id(), recipient.id()).id();
        connections.respond(recipient.id(), connection, ConnectionService.Decision.ACCEPT);
        return connection;
    }

    private String path(UUID connection) { return "/chat/" + connection; }

    @Test
    void blocksPendingUnverifiedAnonymousAndUnrelatedAccounts() throws Exception {
        Member sender = member("Ada", true);
        Member peer = member("Grace", true);
        Member stranger = member("Outside", true);
        Member unverified = member("Unverified", false);
        var pending = connections.send(sender.id(), peer.id()).id();
        mvc.perform(get(path(pending) + "/messages").cookie(sender.cookie())).andExpect(status().isNotFound());
        connections.respond(peer.id(), pending, ConnectionService.Decision.ACCEPT);
        mvc.perform(get(path(pending) + "/messages")).andExpect(status().isUnauthorized());
        mvc.perform(get(path(pending) + "/messages").cookie(stranger.cookie())).andExpect(status().isNotFound());
        mvc.perform(get(path(pending) + "/messages").cookie(unverified.cookie())).andExpect(status().isNotFound());
        mvc.perform(post(path(pending) + "/messages").cookie(stranger.cookie()).with(csrf()).contentType("application/json")
                .content(payload(UUID.randomUUID(), "No access"))).andExpect(status().isNotFound());
        mvc.perform(post(path(pending) + "/messages").cookie(sender.cookie()).contentType("application/json")
                .content(payload(UUID.randomUUID(), "Missing CSRF"))).andExpect(status().isForbidden());
        mvc.perform(put(path(pending) + "/read").cookie(stranger.cookie()).with(csrf()).contentType("application/json")
                .content("{\"messageId\":\"1\"}")).andExpect(status().isNotFound());
    }

    @Test
    void savesPlainTextDeduplicatesRetriesAndRecordsOnlyIncomingReads() throws Exception {
        Member sender = member("Ada", true);
        Member peer = member("Grace", true);
        UUID connection = accepted(sender, peer);
        UUID clientId = UUID.randomUUID();
        JsonNode first = send(sender, connection, clientId, "  Hello <world>  ");
        JsonNode retry = send(sender, connection, clientId, "Hello <world>");
        assertThat(retry.get("id")).isEqualTo(first.get("id"));
        assertThat(first.get("body").asText()).isEqualTo("Hello <world>");
        mvc.perform(post(path(connection) + "/messages").cookie(sender.cookie()).with(csrf()).contentType("application/json")
                .content(payload(clientId, "different body"))).andExpect(status().isConflict());
        String id = first.path("id").asText();
        String body = json.writeValueAsString(Map.of("messageId", id));
        mvc.perform(put(path(connection) + "/read").cookie(sender.cookie()).with(csrf())
                .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        mvc.perform(put(path(connection) + "/read").cookie(peer.cookie()).with(csrf())
                .contentType("application/json").content(body)).andExpect(status().isOk());
        var second = send(sender, connection, UUID.randomUUID(), "Next");
        String nextId = second.path("id").asText();
        mvc.perform(put(path(connection) + "/read").cookie(peer.cookie()).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(Map.of("messageId", nextId))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.myReadThrough").value(nextId));
        mvc.perform(put(path(connection) + "/read").cookie(peer.cookie()).with(csrf())
                .contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.myReadThrough").value(nextId));
        mvc.perform(get(path(connection) + "/messages").cookie(sender.cookie())).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].body").value("Hello <world>"))
                .andExpect(jsonPath("$.partnerReadThrough").value(nextId))
                .andExpect(jsonPath("$.partner.email").doesNotExist());
    }

    @Test
    void historyPagesOlderMessagesAndRecoversMissedMessagesInOrder() throws Exception {
        Member sender = member("Ada", true);
        Member peer = member("Grace", true);
        UUID connection = accepted(sender, peer);
        for (int index = 1; index <= 32; index++) {
            chat.send(sender.id(), connection, UUID.randomUUID(), "Message " + index);
        }
        var recent = chat.history(peer.id(), connection, null, null);
        assertThat(recent.hasMore()).isTrue();
        assertThat(recent.items()).hasSize(30);
        assertThat(recent.items().getFirst().body()).isEqualTo("Message 3");
        var older = chat.history(peer.id(), connection, Long.valueOf(recent.items().getFirst().id()), null);
        assertThat(older.hasMore()).isFalse();
        assertThat(older.items()).extracting(ChatService.Message::body).containsExactly("Message 1", "Message 2");
        var missed = chat.history(peer.id(), connection, null, Long.valueOf(recent.items().getFirst().id()));
        assertThat(missed.items()).hasSize(29);
        assertThat(missed.items().getLast().body()).isEqualTo("Message 32");
    }

    @Test
    void socketsRequireOriginAndMembershipAndSignalOnlyCommittedChanges() throws Exception {
        Member sender = member("Ada", true);
        Member peer = member("Grace", true);
        Member stranger = member("Outside", true);
        UUID connection = accepted(sender, peer);
        var listener = new Listener();
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            assertHandshakeStatus(client, connection, stranger, ORIGIN, 404);
            assertHandshakeStatus(client, connection, peer, "http://other.example", 403);
            assertHandshakeStatus(client, connection, null, ORIGIN, 401);

            var socket = open(client, connection, peer, ORIGIN, listener).get(5, TimeUnit.SECONDS);
            try {
                var message = chat.send(sender.id(), connection, UUID.randomUUID(), "Live hello");
                assertThat(listener.frames.poll(5, TimeUnit.SECONDS)).isEqualTo("{\"type\":\"sync\"}");
                assertThat(chat.history(peer.id(), connection, null, null).items()).containsExactly(message);
                var senderListener = new Listener();
                var senderSocket = open(client, connection, sender, ORIGIN, senderListener).get(5, TimeUnit.SECONDS);
                try {
                    chat.markRead(peer.id(), connection, Long.parseLong(message.id()));
                    assertThat(senderListener.frames.poll(5, TimeUnit.SECONDS)).isEqualTo("{\"type\":\"sync\"}");
                    assertThat(chat.history(sender.id(), connection, null, null).partnerReadThrough()).isEqualTo(message.id());

                    sessions.revoke(peer.token());
                    chat.send(sender.id(), connection, UUID.randomUUID(), "After session revocation");
                    assertThat(listener.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1008);
                } finally {
                    senderSocket.abort();
                }
            } finally {
                socket.abort();
            }
        }
    }

    private CompletableFuture<WebSocket> open(HttpClient client, UUID connection, Member member,
            String origin, Listener listener) {
        var builder = client.newWebSocketBuilder().header("Origin", origin);
        if (member != null) builder.header("Cookie", "token=" + member.token());
        return builder.buildAsync(URI.create("ws://localhost:" + port + "/api/chat/live?connection=" + connection),
                listener);
    }

    private void assertHandshakeStatus(HttpClient client, UUID connection, Member member, String origin, int status) {
        assertThatThrownBy(() -> open(client, connection, member, origin, new Listener()).get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(WebSocketHandshakeException.class).satisfies(error ->
                        assertThat(((WebSocketHandshakeException) error.getCause()).getResponse().statusCode())
                                .isEqualTo(status));
    }

    private JsonNode send(Member member, UUID connection, UUID clientId, String body) throws Exception {
        var response = mvc.perform(post(path(connection) + "/messages").cookie(member.cookie()).with(csrf())
                .contentType("application/json").content(payload(clientId, body))).andExpect(status().isOk())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private String payload(UUID clientId, String body) throws Exception {
        return json.writeValueAsString(Map.of("clientId", clientId, "body", body));
    }

    private static final class Listener implements WebSocket.Listener {
        final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            frames.add(data.toString());
            socket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
            closed.complete(statusCode);
            return null;
        }
    }
}
