package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A member's request to change their monthly savings or withdraw part of them. */
@Entity
@Table(name = "cooperative_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CooperativeRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "membership_id") private CooperativeMembership membership;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private RequestKind kind;
    /** The new monthly amount, or the amount to withdraw. */
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(length = 500) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private RequestStatus status = RequestStatus.PENDING;
    /** For an approved change: the first payroll month (yyyy-MM) it applies to. */
    @Column(name = "effective_period", length = 7) private String effectivePeriod;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note", length = 500) private String decisionNote;
    @Column(name = "paid_on") private LocalDate paidOn;
    @Column(name = "payment_reference", length = 100) private String paymentReference;
    @Column(name = "paid_by") private String paidBy;
}
