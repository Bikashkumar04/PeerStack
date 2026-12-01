package com.peerstack.profile;

import jakarta.persistence.*;
import java.time.LocalDate;

@Embeddable
public class Education {
    private String institution;
    private String degree;
    private LocalDate startDate;
    private LocalDate endDate;

    protected Education() {}
    Education(ProfileDetails.Education value) {
        institution = value.institution().strip();
        degree = value.degree().strip();
        startDate = value.startDate();
        endDate = value.endDate();
    }
    ProfileDetails.Education view() {
        return new ProfileDetails.Education(institution, degree, startDate, endDate);
    }
}
