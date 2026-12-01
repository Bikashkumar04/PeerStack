package com.peerstack;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peerstack.identity.*;
import com.peerstack.profile.*;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ProfileTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired SessionService sessions;
    @Autowired JdbcTemplate jdbc;
    @Autowired AvatarCleanup cleanup;
    @MockitoBean CloudinaryClient cloudinary;

    private Cookie login() {
        var user = users.save(new User(UUID.randomUUID() + "@example.test", null, true));
        return new Cookie("token", sessions.create(user.getId()));
    }

    private ProfileDetails details() {
        return new ProfileDetails("Ada Lovelace", "Developer", "I build useful tools.", "London",
                "https://example.test", "https://github.com/ada", "https://www.linkedin.com/in/ada",
                List.of(" Java ", "JAVA", "React"),
                List.of(new ProfileDetails.Education("University", "Computer science",
                        LocalDate.of(2018, 1, 1), LocalDate.of(2021, 1, 1))),
                List.of(new ProfileDetails.Experience("Studio", "Engineer", LocalDate.of(2022, 1, 1), null)));
    }

    private MockMultipartFile image() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", output);
        return new MockMultipartFile("file", "photo.png", "image/png", output.toByteArray());
    }

    @Test
    void profileRoundTripNormalizesSkillsAndReplacesNestedEntries() throws Exception {
        Cookie owner = login();
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.details.displayName").value(""));
        mvc.perform(put("/profiles/me").cookie(owner).with(csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(details()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.details.skills.length()").value(2))
                .andExpect(jsonPath("$.details.skills[0]").value("java"))
                .andExpect(jsonPath("$.avatarPublicId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist());
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.details.education[0].institution").value("University"))
                .andExpect(jsonPath("$.details.experience[0].role").value("Engineer"));
        var changed = json.valueToTree(details());
        ((com.fasterxml.jackson.databind.node.ObjectNode) changed).putArray("education");
        ((com.fasterxml.jackson.databind.node.ObjectNode) changed).putArray("skills");
        mvc.perform(put("/profiles/me").cookie(owner).with(csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(changed))).andExpect(status().isOk());
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(jsonPath("$.details.education").isEmpty())
                .andExpect(jsonPath("$.details.skills").isEmpty());
    }

    @Test
    void usersCanOnlyReadAndChangeTheirOwnProfileAndNeedCsrf() throws Exception {
        Cookie owner = login();
        Cookie other = login();
        mvc.perform(get("/profiles/me")).andExpect(status().isUnauthorized());
        mvc.perform(put("/profiles/me").cookie(owner).contentType("application/json")
                .content(json.writeValueAsBytes(details()))).andExpect(status().isForbidden());
        var saved = mvc.perform(put("/profiles/me").cookie(owner).with(csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(details()))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String ownerId = json.readTree(saved).get("userId").asText();
        mvc.perform(get("/profiles/me").cookie(other)).andExpect(jsonPath("$.details.displayName").value(""));
        mvc.perform(put("/profiles/" + ownerId).cookie(other).with(csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(details()))).andExpect(status().isForbidden());
        mvc.perform(delete("/profiles/me/avatar").cookie(owner)).andExpect(status().isForbidden());
    }

    @Test
    void invalidUrlsDatesAndOversizedCollectionsDoNotSave() throws Exception {
        Cookie owner = login();
        var invalid = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(details());
        invalid.put("website", "javascript:alert(1)");
        reject(owner, invalid);
        invalid.put("website", "https://example.test");
        invalid.put("githubUrl", "https://github.com.attacker.test/ada");
        reject(owner, invalid);
        invalid.put("githubUrl", "");
        ((com.fasterxml.jackson.databind.node.ObjectNode) invalid.get("education").get(0)).put("endDate", "2017-01-01");
        reject(owner, invalid);
        invalid.putArray("education");
        invalid.put("displayName", " ");
        reject(owner, invalid);
        invalid.put("displayName", "Ada");
        var skills = invalid.putArray("skills");
        for (int i = 0; i < 31; i++) skills.add("skill" + i);
        reject(owner, invalid);
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(jsonPath("$.details.displayName").value(""));
    }

    private void reject(Cookie owner, Object value) throws Exception {
        mvc.perform(put("/profiles/me").cookie(owner).with(csrf()).contentType("application/json")
                .content(json.writeValueAsBytes(value))).andExpect(status().isBadRequest());
    }

    @Test
    void avatarReplacementAndRemovalQueueOnlyOwnedAssets() throws Exception {
        Cookie owner = login();
        Cookie other = login();
        when(cloudinary.upload(anyString(), any())).thenReturn("https://res.cloudinary.com/test/avatar.png");
        mvc.perform(multipart("/profiles/me/avatar").file(image()).cookie(owner).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").isString());
        var ids = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(cloudinary).upload(ids.capture(), any());
        String first = ids.getValue();
        assertThat(jdbc.queryForObject("select count(*) from avatar_cleanup where public_id = ?", Integer.class, first)).isZero();
        mvc.perform(delete("/profiles/me/avatar").cookie(other).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(jsonPath("$.avatarUrl").isString());
        mvc.perform(multipart("/profiles/me/avatar").file(image()).cookie(owner).with(csrf())).andExpect(status().isOk());
        verify(cloudinary, times(2)).upload(ids.capture(), any());
        String second = ids.getValue();
        assertThat(jdbc.queryForObject("select count(*) from avatar_cleanup where public_id = ?", Integer.class, first)).isOne();
        mvc.perform(delete("/profiles/me/avatar").cookie(owner).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/profiles/me").cookie(owner)).andExpect(jsonPath("$.avatarUrl").isEmpty());
        assertThat(jdbc.queryForObject("select count(*) from avatar_cleanup where public_id = ?", Integer.class, second)).isOne();
        // Make just these records eligible; retries must survive a provider failure.
        jdbc.update("update avatar_cleanup set created_at = now() - interval '2 hours' where public_id in (?, ?)", first, second);
        doThrow(new IllegalStateException("offline")).when(cloudinary).delete(anyString());
        cleanup.deleteUnusedImages();
        assertThat(jdbc.queryForObject("select count(*) from avatar_cleanup where public_id in (?, ?)", Integer.class, first, second)).isEqualTo(2);
        doNothing().when(cloudinary).delete(anyString());
        cleanup.deleteUnusedImages();
        assertThat(jdbc.queryForObject("select count(*) from avatar_cleanup where public_id in (?, ?)", Integer.class, first, second)).isZero();
    }

    @Test
    void invalidImagesNeverReachProviderAndFailedUploadsKeepExistingAvatar() throws Exception {
        Cookie owner = login();
        var fake = new MockMultipartFile("file", "fake.png", "image/png", "<script>bad</script>".getBytes());
        mvc.perform(multipart("/profiles/me/avatar").file(fake).cookie(owner).with(csrf())).andExpect(status().isBadRequest());
        verifyNoInteractions(cloudinary);
        when(cloudinary.upload(anyString(), any())).thenReturn("https://res.cloudinary.com/test/original.png");
        mvc.perform(multipart("/profiles/me/avatar").file(image()).cookie(owner).with(csrf())).andExpect(status().isOk());
        when(cloudinary.upload(anyString(), any())).thenThrow(new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Upload unavailable"));
        mvc.perform(multipart("/profiles/me/avatar").file(image()).cookie(owner).with(csrf())).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/profiles/me").cookie(owner))
                .andExpect(jsonPath("$.avatarUrl").value("https://res.cloudinary.com/test/original.png"));
    }
}
