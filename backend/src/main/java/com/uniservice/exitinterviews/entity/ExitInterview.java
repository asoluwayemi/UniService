package com.uniservice.exitinterviews.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;

@Entity
@Table(name = "exit_interviews")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExitInterview extends BaseEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "separation_request_id", nullable = false, unique = true)
    private SeparationRequest separationRequest;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    // Copied at invitation, so the trends keep the unit and category the person left from.
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(name = "unit_name", length = 200) private String unitName;
    @Enumerated(EnumType.STRING) @Column(name = "staff_category", length = 20) private StaffCategory staffCategory;
    @Enumerated(EnumType.STRING) @Column(name = "separation_type", nullable = false, length = 30) private SeparationType separationType;
    @Column(name = "last_working_day", nullable = false) private LocalDate lastWorkingDay;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ExitInterviewStatus status = ExitInterviewStatus.INVITED;
    @Column(name = "invited_at", nullable = false) private Instant invitedAt;
    @Column(name = "submitted_at") private Instant submittedAt;

    // ---- the questionnaire ----
    @Enumerated(EnumType.STRING) @Column(name = "main_reason", length = 30) private ExitReason mainReason;
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "exit_interview_reasons", joinColumns = @JoinColumn(name = "exit_interview_id"))
    @Enumerated(EnumType.STRING) @Column(name = "reason", length = 30, nullable = false)
    @Builder.Default private Set<ExitReason> otherReasons = EnumSet.noneOf(ExitReason.class);
    @Column(name = "rating_job_satisfaction") private Integer ratingJobSatisfaction;
    @Column(name = "rating_supervisor") private Integer ratingSupervisor;
    @Column(name = "rating_pay") private Integer ratingPay;
    @Column(name = "rating_training") private Integer ratingTraining;
    @Column(name = "rating_facilities") private Integer ratingFacilities;
    @Column(name = "would_return") private Boolean wouldReturn;
    @Column(name = "would_recommend") private Boolean wouldRecommend;
    @Column(columnDefinition = "TEXT") private String comments;

    // ---- an interview held in person, recorded by HR ----
    @Column(length = 200) private String interviewer;
    @Column(name = "interview_date") private LocalDate interviewDate;
    @Column(name = "interview_notes", columnDefinition = "TEXT") private String interviewNotes;
    @Column(name = "interview_recorded_by") private String interviewRecordedBy;
    @Column(name = "interview_recorded_at") private Instant interviewRecordedAt;
}
