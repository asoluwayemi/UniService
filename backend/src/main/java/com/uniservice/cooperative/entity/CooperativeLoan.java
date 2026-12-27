package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/** A loan from a cooperative society to one of its members, repaid through payroll. Separate from university loans. */
@Entity
@Table(name = "cooperative_loans")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CooperativeLoan extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "membership_id") private CooperativeMembership membership;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal principal;
    @Column(name = "interest_rate", nullable = false, precision = 5, scale = 2) @Builder.Default private BigDecimal interestRate = BigDecimal.ZERO;
    @Column(name = "total_repayable", nullable = false, precision = 14, scale = 2) private BigDecimal totalRepayable;
    @Column(nullable = false) private int months;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal installment;
    @Column(name = "start_period", length = 7) private String startPeriod;
    @Column(nullable = false, length = 500) private String purpose;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) @Builder.Default private CoopLoanStatus status = CoopLoanStatus.AWAITING_GUARANTORS;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note", length = 500) private String decisionNote;
    @Column(name = "completed_at") private Instant completedAt;
}
