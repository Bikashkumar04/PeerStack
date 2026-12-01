package com.peerstack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peerstack.connection.ConnectionService;
import com.peerstack.identity.SessionService;
import com.peerstack.identity.User;
import com.peerstack.identity.UserRepository;
import com.peerstack.profile.ProfileDetails;
import com.peerstack.profile.ProfileService;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DiscoveryTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @Autowired ProfileService profiles;
    @Autowired ConnectionService connections;
    @Autowired JdbcClient jdbc;
    @Autowired EntityManager entityManager;

    private record Member(UUID id, Cookie cookie) {}

    private Member member(String name, boolean verified, String skill, boolean matchingHistory) {
        User user = users.save(new User(UUID.randomUUID() + "@example.test", null, verified));
        var start = LocalDate.of(2021, 1, 1);
        var education = new ProfileDetails.Education("Sample University", "Computer Science", start, null);
        var work = new ProfileDetails.Experience("Sample Studio", "Developer", start, null);
        profiles.update(user.getId(), new ProfileDetails(name, "Engineer", "About me", "Sample City",
                "", "", "", List.of(skill), matchingHistory ? List.of(education) : List.of(),
                matchingHistory ? List.of(work) : List.of()));
        return new Member(user.getId(), new Cookie("token", sessions.create(user.getId())));
    }

    private void preferences(Member member, String mode, int radius, boolean discoverable, Map<String, Double> location)
            throws Exception {
        mvc.perform(put("/discovery/preferences").cookie(member.cookie()).with(csrf())
                .contentType("application/json").content(json.writeValueAsBytes(Map.of(
                        "mode", mode, "radiusKm", radius, "discoverable", discoverable, "location", location))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value(mode));
    }

    private Map<String, Double> at(double latitude, double longitude) {
        return Map.of("latitude", latitude, "longitude", longitude);
    }

    private JsonNode recommendations(Member member) throws Exception {
        return json.readTree(mvc.perform(get("/discovery/recommendations").cookie(member.cookie()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsByteArray());
    }

    private List<String> names(JsonNode matches) {
        return StreamSupport.stream(matches.spliterator(), false)
                .map(match -> match.path("member").path("displayName").asText()).toList();
    }

    @Test
    void radiusAndRankingUsePostgisAndProfileSignals() throws Exception {
        Member viewer = member("Viewer", true, "Java", true);
        Member nearest = member("Nearest", true, "Rust", false);
        Member peer = member("Strong match", true, "Java", true);
        Member farther = member("Farther", true, "Java", false);
        Member hidden = member("Hidden", true, "Java", true);
        preferences(viewer, "NEARBY", 10, false, at(0, 0));
        preferences(nearest, "ANYWHERE", 50, true, at(0, 0));
        preferences(peer, "ANYWHERE", 50, true, at(0, .05));
        preferences(farther, "ANYWHERE", 50, true, at(0, .25));
        preferences(hidden, "ANYWHERE", 50, false, at(0, 0));

        JsonNode close = recommendations(viewer);
        assertThat(names(close)).containsExactly("Strong match", "Nearest");
        JsonNode top = close.get(0);
        assertThat(top.path("sharedSkills").asInt()).isOne();
        assertThat(top.path("educationMatch").asBoolean()).isTrue();
        assertThat(top.path("experienceMatch").asBoolean()).isTrue();
        assertThat(top.path("distanceKm").asInt()).isEqualTo(5);
        assertThat(top.findValue("latitude")).isNull();
        assertThat(top.findValue("longitude")).isNull();
        assertThat(top.findValue("email")).isNull();

        preferences(viewer, "NEARBY", 30, false, at(0, 0));
        assertThat(names(recommendations(viewer))).containsExactly("Strong match", "Farther", "Nearest");
        mvc.perform(delete("/discovery/location").cookie(viewer.cookie()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("ANYWHERE"))
                .andExpect(jsonPath("$.hasLocation").value(false));
        JsonNode anywhere = recommendations(viewer);
        assertThat(names(anywhere)).containsExactly("Strong match", "Farther", "Nearest");
        assertThat(anywhere.get(0).get("distanceKm").isNull()).isTrue();
    }

    @Test
    void excludesIgnoredAndConnectedProfilesAndKeepsIgnoresPersonal() throws Exception {
        Member viewer = member("Viewer", true, "Java", true);
        Member ignored = member("Ignored", true, "Java", true);
        Member connected = member("Connected", true, "Java", true);
        Member otherViewer = member("Other viewer", true, "Java", true);
        preferences(ignored, "ANYWHERE", 50, true, at(0, 0));
        preferences(connected, "ANYWHERE", 50, true, at(0, 0));

        mvc.perform(put("/discovery/ignores/" + ignored.id()).cookie(viewer.cookie()).with(csrf()))
                .andExpect(status().isOk());
        connections.send(viewer.id(), connected.id());
        entityManager.flush(); // The JDBC query sees committed writes in a real request.
        assertThat(names(recommendations(viewer))).isEmpty();
        assertThat(names(recommendations(otherViewer))).containsExactlyInAnyOrder("Ignored", "Connected");
    }

    @Test
    void validatesAccessCoordinatesAndNearbyWithoutLocation() throws Exception {
        Member viewer = member("Viewer", true, "Java", false);
        Member unverified = member("Unverified", false, "Java", false);
        mvc.perform(get("/discovery/recommendations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/discovery/preferences").cookie(unverified.cookie())).andExpect(status().isForbidden());
        mvc.perform(get("/discovery/preferences").cookie(viewer.cookie())).andExpect(status().isOk())
                .andExpect(jsonPath("$.discoverable").value(false)).andExpect(jsonPath("$.radiusKm").value(50));

        String noLocation = "{\"mode\":\"NEARBY\",\"radiusKm\":50,\"discoverable\":true}";
        mvc.perform(put("/discovery/preferences").cookie(viewer.cookie()).with(csrf())
                .contentType("application/json").content(noLocation)).andExpect(status().isBadRequest());
        mvc.perform(put("/discovery/preferences").cookie(viewer.cookie())
                .contentType("application/json").content(noLocation)).andExpect(status().isForbidden());
        String invalidLocation = """
                {"mode":"NEARBY","radiusKm":50,"discoverable":true,"location":{"latitude":91,"longitude":0}}
                """;
        mvc.perform(put("/discovery/preferences").cookie(viewer.cookie()).with(csrf())
                .contentType("application/json").content(invalidLocation)).andExpect(status().isBadRequest());
        mvc.perform(put("/discovery/preferences").cookie(viewer.cookie()).with(csrf())
                .contentType("application/json").content(noLocation.replace("50", "101")))
                .andExpect(status().isBadRequest());
        preferences(viewer, "NEARBY", 50, true, at(12.976, 77.587));
        mvc.perform(put("/discovery/preferences").cookie(viewer.cookie()).with(csrf())
                .contentType("application/json").content(noLocation))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasLocation").value(true))
                .andExpect(jsonPath("$.latitude").doesNotExist());
        Double longitude = jdbc.sql("""
                SELECT public.ST_X(location::public.geometry) FROM discovery_preferences WHERE user_id = :id
                """).param("id", viewer.id()).query(Double.class).single();
        assertThat(longitude).isEqualTo(77.6);
    }
}
