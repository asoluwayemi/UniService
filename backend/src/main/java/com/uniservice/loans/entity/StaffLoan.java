package com.uniservice.loans.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "staff_loans")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StaffLoan extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private LoanKind kind;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private LoanStatus status = LoanStatus.REQUESTED;
    @Column(nullable = false) private BigDecimal principal;
    @Column(name = "interest_rate", nullable = false) @Builder.Default private BigDecimal interestRate = BigDecimal.ZERO;
    @Column(name = "total_repayable", nullable = false) private BigDecimal totalRepayable;
    @Column(nullable = false) private int months;
    @Column(nullable = false) private BigDecimal installment;
    /** yyyy-MM of the first payroll deduction; set on approval. */
    @Column(name = "start_period", length = 7) private String startPeriod;
    @Column(length = 1000) private String purpose;
    @Column(name = "decision_comment", length = 1000) private String decisionComment;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "completed_at") private Instant completedAt;
}
