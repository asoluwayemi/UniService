package com.uniservice.loans.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "loan_repayments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LoanRepayment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "loan_id", nullable = false) private StaffLoan loan;
    @Column(nullable = false) private BigDecimal amount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private RepaymentSource source;
    /** Payroll month (yyyy-MM) for payroll deductions. */
    @Column(length = 7) private String period;
    @Column(name = "paid_on", nullable = false) private LocalDate paidOn;
    @Column(length = 500) private String note;
    @Column(name = "recorded_by") private String recordedBy;
}
