package com.peerstack.profile;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "profiles")
public class Profile {
    @Id private UUID userId;
    private String displayName = "";
    private String headline = "";
    private String bio = "";
    private String city = "";
    private String website = "";
    private String githubUrl = "";
    private String linkedinUrl = "";
    private String avatarUrl;
    private String avatarPublicId;
    private Instant updatedAt = Instant.now();

    @BatchSize(size = 12)
    @ElementCollection
    @CollectionTable(name = "profile_skills", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "skill")
    private Set<String> skills = new TreeSet<>();

    @BatchSize(size = 12)
    @ElementCollection
    @CollectionTable(name = "profile_education", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "position")
    private List<Education> education = new ArrayList<>();

    @BatchSize(size = 12)
    @ElementCollection
    @CollectionTable(name = "profile_experience", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "position")
    private List<Experience> experience = new ArrayList<>();

    protected Profile() {}
    Profile(UUID userId) { this.userId = userId; }

    void update(ProfileDetails details) {
        displayName = details.displayName().strip();
        headline = details.headline().strip();
        bio = details.bio().strip();
        city = details.city().strip();
        website = details.website().strip();
        githubUrl = details.githubUrl().strip();
        linkedinUrl = details.linkedinUrl().strip();
        skills.clear();
        details.skills().forEach(skill -> skills.add(skill.strip().toLowerCase(Locale.ROOT)));
        education.clear();
        details.education().forEach(value -> education.add(new Education(value)));
        experience.clear();
        details.experience().forEach(value -> experience.add(new Experience(value)));
        updatedAt = Instant.now();
    }

    String avatarPublicId() { return avatarPublicId; }
    void avatar(String url, String publicId) {
        avatarUrl = url;
        avatarPublicId = publicId;
        updatedAt = Instant.now();
    }

    public View view() {
        var details = new ProfileDetails(displayName, headline, bio, city, website, githubUrl,
                linkedinUrl, skills.stream().sorted().toList(),
                education.stream().map(Education::view).toList(),
                experience.stream().map(Experience::view).toList());
        return new View(userId, details, avatarUrl, updatedAt);
    }

    public Card card() {
        return new Card(userId, displayName, headline, avatarUrl);
    }

    public record Card(UUID userId, String displayName, String headline, String avatarUrl) {}

    public record View(UUID userId, ProfileDetails details, String avatarUrl, Instant updatedAt) {}
}
