package com.peerstack.profile;

import jakarta.persistence.*;
import java.time.LocalDate;

@Embeddable
public class Experience {
    private String company;
    private String role;
    private LocalDate startDate;
    private LocalDate endDate;

    protected Experience() {}
    Experience(ProfileDetails.Experience value) {
        company = value.company().strip();
        role = value.role().strip();
        startDate = value.startDate();
        endDate = value.endDate();
    }
    ProfileDetails.Experience view() {
        return new ProfileDetails.Experience(company, role, startDate, endDate);
    }
}
