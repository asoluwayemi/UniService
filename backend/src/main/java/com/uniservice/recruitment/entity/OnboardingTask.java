package com.uniservice.recruitment.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "onboarding_tasks")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OnboardingTask extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Column(nullable = false, length = 200) private String title;
    @Column(length = 1000) private String description;
    @Column(name = "due_date") private LocalDate dueDate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private OnboardingTaskStatus status = OnboardingTaskStatus.PENDING;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "completed_by", length = 255) private String completedBy;
}
