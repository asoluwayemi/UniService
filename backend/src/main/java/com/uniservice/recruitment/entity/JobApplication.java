package com.uniservice.recruitment.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "job_applications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class JobApplication extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "vacancy_id", nullable = false)
    private JobVacancy vacancy;
    @Column(name = "first_name", nullable = false, length = 100) private String firstName;
    @Column(name = "last_name", nullable = false, length = 100) private String lastName;
    @Column(nullable = false, length = 120) private String email;
    @Column(length = 30) private String phone;
    @Column(name = "cover_letter", length = 4000) private String coverLetter;
    @Column(name = "cv_url", length = 500) private String cvUrl;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) @Builder.Default
    private ApplicationStatus status = ApplicationStatus.APPLIED;
    @Column(name = "interview_at") private Instant interviewAt;
    @Column(name = "interview_notes", length = 2000) private String interviewNotes;
    private Integer rating;
    @Column(name = "offer_details", length = 2000) private String offerDetails;
    @Column(name = "offered_at") private Instant offeredAt;
    @Column(name = "rejection_reason", length = 1000) private String rejectionReason;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
}
