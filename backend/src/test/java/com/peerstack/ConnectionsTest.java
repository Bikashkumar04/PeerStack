package com.peerstack;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peerstack.connection.ConnectionService;
import com.peerstack.identity.SessionService;
import com.peerstack.identity.User;
import com.peerstack.identity.UserRepository;
import com.peerstack.profile.ProfileDetails;
import com.peerstack.profile.ProfileService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ConnectionsTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @Autowired ProfileService profiles;
    @Autowired ConnectionService connections;

    private record Member(UUID id, Cookie cookie) {}

    private Member member(String name, boolean verified) {
        var user = users.save(new User(UUID.randomUUID() + "@example.test", null, verified));
        profiles.update(user.getId(), new ProfileDetails(name, "Engineer", "Private bio", "",
                "", "", "", List.of(), List.of(), List.of()));
        return new Member(user.getId(), new Cookie("token", sessions.create(user.getId())));
    }

    private String request(Member sender, Member recipient) throws Exception {
        var response = mvc.perform(post("/connections").cookie(sender.cookie()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(payload(recipient)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("id").asText();
    }

    private String payload(Member recipient) {
        return "{\"recipientId\":\"" + recipient.id() + "\"}";
    }

    @Test
    void recipientAcceptsAndBothMembersSeeTheConnection() throws Exception {
        Member sender = member("Ada", true);
        Member recipient = member("Grace", true);
        Member stranger = member("Linus", true);
        mvc.perform(get("/connections/preview/" + recipient.id()).cookie(sender.cookie()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Grace"))
                .andExpect(jsonPath("$.email").doesNotExist()).andExpect(jsonPath("$.bio").doesNotExist());
        String id = request(sender, recipient);
        assertThat(request(sender, recipient)).isEqualTo(id);

        mvc.perform(get("/connections").cookie(recipient.cookie()))
                .andExpect(jsonPath("$.items[0].member.displayName").value("Ada"))
                .andExpect(jsonPath("$.hasMore").value(false));
        mvc.perform(get("/connections?view=OUTGOING").cookie(sender.cookie()))
                .andExpect(jsonPath("$.items[0].id").value(id));
        mvc.perform(get("/connections").cookie(stranger.cookie())).andExpect(jsonPath("$.items").isEmpty());
        var path = "/connections/" + id;
        var decision = "{\"decision\":\"ACCEPT\"}";
        mvc.perform(patch(path).cookie(stranger.cookie()).with(csrf()).contentType("application/json").content(decision))
                .andExpect(status().isNotFound());
        mvc.perform(patch(path).cookie(sender.cookie()).with(csrf()).contentType("application/json").content(decision))
                .andExpect(status().isForbidden());
        mvc.perform(patch(path).cookie(recipient.cookie()).contentType("application/json").content(decision))
                .andExpect(status().isForbidden());
        mvc.perform(patch(path).cookie(recipient.cookie()).with(csrf()).contentType("application/json").content(decision))
                .andExpect(status().isOk());
        for (var participant : List.of(sender, recipient)) {
            mvc.perform(get("/connections?view=ACCEPTED").cookie(participant.cookie()))
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andExpect(jsonPath("$.items[0].id").value(id));
        }
        mvc.perform(get("/connections").cookie(recipient.cookie())).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(delete(path).cookie(sender.cookie()).with(csrf())).andExpect(status().isConflict());
    }

    @Test
    void declineStopsRepeatRequestsAndWithdrawLeavesNoPendingRequest() throws Exception {
        Member sender = member("Ada", true);
        Member recipient = member("Grace", true);
        String id = request(sender, recipient);
        var path = "/connections/" + id;
        mvc.perform(patch(path).cookie(recipient.cookie()).with(csrf()).contentType("application/json")
                .content("{\"decision\":\"DECLINE\"}")).andExpect(status().isOk());
        mvc.perform(post("/connections").cookie(sender.cookie()).with(csrf()).contentType("application/json")
                .content(payload(recipient))).andExpect(status().isConflict());
        String reopened = request(recipient, sender);
        assertThat(reopened).isNotEqualTo(id);
        var reopenedPath = "/connections/" + reopened;
        mvc.perform(delete(reopenedPath).cookie(sender.cookie()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete(reopenedPath).cookie(recipient.cookie()).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/connections").cookie(sender.cookie())).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void rejectsAnonymousUnverifiedAndSelfRequests() throws Exception {
        Member verified = member("Ada", true);
        Member unverified = member("Grace", false);
        mvc.perform(get("/connections")).andExpect(status().isUnauthorized());
        mvc.perform(get("/connections").cookie(unverified.cookie())).andExpect(status().isForbidden());
        mvc.perform(post("/connections").cookie(unverified.cookie()).with(csrf()).contentType("application/json")
                .content(payload(verified))).andExpect(status().isForbidden());
        mvc.perform(post("/connections").cookie(verified.cookie()).with(csrf()).contentType("application/json")
                .content(payload(unverified))).andExpect(status().isNotFound());
        mvc.perform(post("/connections").cookie(verified.cookie()).with(csrf()).contentType("application/json")
                .content(payload(verified))).andExpect(status().isBadRequest());
    }

    @Test
    void simultaneousRequestsInOppositeDirectionsCreateOnlyOnePendingRequest() throws Exception {
        Member first = member("Ada", true);
        Member second = member("Grace", true);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var left = executor.submit(() -> sendAfter(start, first, second));
            var right = executor.submit(() -> sendAfter(start, second, first));
            start.countDown();
            assertThat(List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        var firstIncoming = connections.list(first.id(), ConnectionService.View.INCOMING, 0);
        var secondIncoming = connections.list(second.id(), ConnectionService.View.INCOMING, 0);
        assertThat(firstIncoming.items().size() + secondIncoming.items().size()).isOne();
    }

    private int sendAfter(CountDownLatch start, Member sender, Member recipient) throws InterruptedException {
        start.await();
        try {
            connections.send(sender.id(), recipient.id());
            return 200;
        } catch (ResponseStatusException error) {
            return error.getStatusCode().value();
        }
    }
}
