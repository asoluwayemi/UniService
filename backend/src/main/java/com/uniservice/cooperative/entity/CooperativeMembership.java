package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A staff member's membership of a society. {@code monthlyAmount} is the amount chosen when joining; approved
 * changes take over from their effective month (see {@link CooperativeRequest}).
 */
@Entity
@Table(name = "cooperative_memberships")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CooperativeMembership extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "society_id") private CooperativeSociety society;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "monthly_amount", nullable = false, precision = 14, scale = 2) private BigDecimal monthlyAmount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private MembershipStatus status = MembershipStatus.APPLIED;
    @Column(name = "applied_on", nullable = false) private LocalDate appliedOn;
    /** First payroll month (yyyy-MM) savings are deducted, set on approval. */
    @Column(name = "start_period", length = 7) private String startPeriod;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note", length = 500) private String decisionNote;
}
