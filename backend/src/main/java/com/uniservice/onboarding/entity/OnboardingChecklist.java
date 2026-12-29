package com.uniservice.onboarding.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One new hire's onboarding, made from a template (or, for older records, the former fixed checklist). */
@Entity
@Table(name = "onboarding_checklists")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OnboardingChecklist extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "template_id") private OnboardingTemplate template;
    @Column(name = "template_name", length = 150) private String templateName;
    /** The resumption date; task due dates count from it. */
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ChecklistStatus status = ChecklistStatus.IN_PROGRESS;
    @Column(name = "completed_at") private Instant completedAt;

    @OneToMany(mappedBy = "checklist", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @Builder.Default
    private List<OnboardingTask> tasks = new ArrayList<>();
}
