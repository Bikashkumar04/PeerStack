package com.peerstack.discovery;

import com.peerstack.identity.User;
import com.peerstack.identity.UserRepository;
import com.peerstack.profile.Profile;
import com.peerstack.profile.ProfileDetails;
import com.peerstack.profile.ProfileRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.FORBIDDEN;

@Service
public class DiscoveryService {
    public enum Mode { ANYWHERE, NEARBY }
    public record Preferences(Mode mode, int radiusKm, boolean discoverable, boolean hasLocation) {}
    public record Location(@NotNull Double latitude, @NotNull Double longitude) {}
    public record PreferenceUpdate(@NotNull Mode mode, @NotNull @Min(5) @Max(100) Integer radiusKm,
            @NotNull Boolean discoverable, @Valid Location location) {}
    public record Recommendation(Profile.Card member, ProfileDetails details, int sharedSkills,
            boolean educationMatch, boolean experienceMatch, Integer distanceKm) {}

    private static final double GRID_STEPS_PER_DEGREE = 20.0;

    private final DiscoveryRepository discovery;
    private final UserRepository users;
    private final ProfileRepository profiles;

    DiscoveryService(DiscoveryRepository discovery, UserRepository users, ProfileRepository profiles) {
        this.discovery = discovery;
        this.users = users;
        this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public Preferences preferences(UUID userId) {
        requireVerified(users.findById(userId).orElse(null));
        return discovery.preferences(userId);
    }

    @Transactional
    public Preferences update(UUID userId, PreferenceUpdate update) {
        requireVerified(users.lockById(userId).orElse(null));
        Location location = update.location();
        if (location == null && update.mode() == Mode.NEARBY && !discovery.preferences(userId).hasLocation()) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose a city or use your device location for Nearby.");
        }
        Double latitude = location == null ? null : coarseCoordinate(location.latitude(), 90);
        Double longitude = location == null ? null : coarseCoordinate(location.longitude(), 180);
        discovery.save(userId, update, latitude, longitude);
        return discovery.preferences(userId);
    }

    @Transactional
    public Preferences clearLocation(UUID userId) {
        requireVerified(users.lockById(userId).orElse(null));
        discovery.clearLocation(userId);
        return discovery.preferences(userId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Recommendation> recommendations(UUID userId) {
        requireVerified(users.findById(userId).orElse(null));
        Preferences preferences = discovery.preferences(userId);
        var ranked = discovery.recommendations(userId, preferences.mode());
        var ids = ranked.stream().map(DiscoveryRepository.Match::memberId).toList();
        var members = profiles.findAllById(ids).stream()
                .collect(Collectors.toMap(profile -> profile.card().userId(), Function.identity()));
        return ranked.stream().map(match -> {
            Profile profile = members.get(match.memberId());
            return new Recommendation(profile.card(), profile.view().details(), match.sharedSkills(),
                    match.educationMatch(), match.experienceMatch(), match.distanceKm());
        }).toList();
    }

    @Transactional
    public void ignore(UUID userId, UUID ignoredId) {
        requireVerified(users.findById(userId).orElse(null));
        if (userId.equals(ignoredId)) {
            throw new ResponseStatusException(BAD_REQUEST, "You cannot ignore yourself.");
        }
        discovery.ignore(userId, ignoredId);
    }

    private static void requireVerified(User user) {
        if (user == null || !user.isEmailVerified()) {
            throw new ResponseStatusException(FORBIDDEN, "Verify your email to use Discover.");
        }
    }

    private static double coarseCoordinate(double value, int max) {
        if (!Double.isFinite(value) || value < -max || value > max) {
            throw new ResponseStatusException(BAD_REQUEST, "The selected location is invalid.");
        }
        return Math.round(value * GRID_STEPS_PER_DEGREE) / GRID_STEPS_PER_DEGREE;
    }
}
