package com.peerstack.profile;

import com.peerstack.identity.UserRepository;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class ProfileService {
    private final ProfileRepository profiles;
    private final UserRepository users;

    public ProfileService(ProfileRepository profiles, UserRepository users) {
        this.profiles = profiles;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Profile.View mine(UUID userId) {
        return profiles.findById(userId).orElseGet(() -> new Profile(userId)).view();
    }

    @Transactional
    public Profile.View update(UUID userId, ProfileDetails details) {
        validateLink(details.website(), null);
        validateLink(details.githubUrl(), "github.com");
        validateLink(details.linkedinUrl(), "linkedin.com");
        details.education().forEach(value -> validateDates(value.startDate(), value.endDate()));
        details.experience().forEach(value -> validateDates(value.startDate(), value.endDate()));
        Profile profile = lock(userId);
        profile.update(details);
        return profile.view();
    }

    // Lock the owning account as well, so concurrent first saves cannot create duplicate profiles.
    Profile lock(UUID userId) {
        users.lockById(userId).orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "Please sign in"));
        return profiles.findById(userId).orElseGet(() -> profiles.save(new Profile(userId)));
    }

    private void validateDates(LocalDate start, LocalDate end) {
        if (end != null && end.isBefore(start)) {
            throw new ResponseStatusException(BAD_REQUEST, "End dates must be on or after start dates.");
        }
    }

    private void validateLink(String value, String expectedHost) {
        if (value.isBlank()) return;
        try {
            URI uri = URI.create(value.strip());
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getUserInfo() != null
                    || uri.getPort() != -1 || (expectedHost != null
                    && !host.equalsIgnoreCase(expectedHost) && !host.equalsIgnoreCase("www." + expectedHost))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(BAD_REQUEST, expectedHost == null
                    ? "Website must be a valid HTTPS URL." : "Use an HTTPS link on " + expectedHost + ".");
        }
    }
}
