package com.peerstack.profile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

public record ProfileDetails(
        @NotBlank @Size(max = 80) String displayName,
        @NotNull @Size(max = 160) String headline,
        @NotNull @Size(max = 2000) String bio,
        @NotNull @Size(max = 100) String city,
        @NotNull @Size(max = 300) String website,
        @NotNull @Size(max = 300) String githubUrl,
        @NotNull @Size(max = 300) String linkedinUrl,
        @NotNull @Size(max = 30) List<@NotBlank @Size(max = 50) String> skills,
        @NotNull @Size(max = 10) List<@NotNull @Valid Education> education,
        @NotNull @Size(max = 10) List<@NotNull @Valid Experience> experience) {

    public record Education(@NotBlank @Size(max = 160) String institution,
            @NotBlank @Size(max = 160) String degree,
            @NotNull @PastOrPresent LocalDate startDate, @PastOrPresent LocalDate endDate) {}

    public record Experience(@NotBlank @Size(max = 160) String company,
            @NotBlank @Size(max = 160) String role,
            @NotNull @PastOrPresent LocalDate startDate, @PastOrPresent LocalDate endDate) {}
}
