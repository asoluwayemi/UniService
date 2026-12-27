package com.uniservice.goals.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** One staff member's goals for one appraisal year. */
@Entity
@Table(name = "goal_plans")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GoalPlan extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(nullable = false) private int year;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private GoalPlanStatus status = GoalPlanStatus.DRAFT;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supervisor_id") private User supervisor;
    @Column(name = "supervisor_comment", length = 2000) private String supervisorComment;
    @Column(name = "submitted_at") private Instant submittedAt;
    @Column(name = "agreed_at") private Instant agreedAt;
    @Column(name = "mid_year_staff_note", length = 2000) private String midYearStaffNote;
    @Column(name = "mid_year_staff_at") private Instant midYearStaffAt;
    @Column(name = "mid_year_supervisor_note", length = 2000) private String midYearSupervisorNote;
    @Column(name = "mid_year_supervisor_at") private Instant midYearSupervisorAt;
    @Column(name = "final_score", precision = 4, scale = 2) private BigDecimal finalScore;
    @Column(name = "scored_at") private Instant scoredAt;
    @Column(name = "carried_to_appraisal_at") private Instant carriedToAppraisalAt;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<Goal> goals = new ArrayList<>();
}
