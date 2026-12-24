package com.uniservice.verification.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** "Hold salary pending verification". Payroll leaves the staff member out of runs while it is not lifted. */
@Entity
@Table(name = "salary_holds")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SalaryHold extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "exercise_id")
    private VerificationExercise exercise;
    @Column(nullable = false, length = 500) private String reason;
    @Column(name = "placed_at", nullable = false) private Instant placedAt;
    @Column(name = "placed_by", nullable = false) private String placedBy;
    @Column(name = "lifted_at") private Instant liftedAt;
    @Column(name = "lifted_by") private String liftedBy;
    @Column(name = "lift_note", length = 500) private String liftNote;

    public boolean isActive() { return liftedAt == null; }
}
