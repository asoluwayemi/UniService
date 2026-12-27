package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** A fellow member named to guarantee a cooperative loan, and whether they agreed. */
@Entity
@Table(name = "cooperative_loan_guarantors")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LoanGuarantor extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "loan_id") private CooperativeLoan loan;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "membership_id") private CooperativeMembership membership;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private GuarantorStatus status = GuarantorStatus.PENDING;
    @Column(name = "responded_at") private Instant respondedAt;
    @Column(length = 500) private String note;
}
