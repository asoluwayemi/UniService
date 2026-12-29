package com.uniservice.unions.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Dues a finalized payroll run deducted from one member for one month; what the remittance report pays over. */
@Entity
@Table(name = "union_dues_deductions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UnionDuesDeduction extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "membership_id") private UnionMembership membership;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "union_id") private StaffUnion union;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    /** yyyy-MM */
    @Column(nullable = false, length = 7) private String period;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(precision = 14, scale = 2) private BigDecimal basic;
    @Column(name = "rate_description", length = 100) private String rateDescription;
    @Column(name = "payroll_run_id") private Long payrollRunId;
}
