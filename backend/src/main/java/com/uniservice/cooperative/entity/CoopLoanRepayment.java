package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.loans.entity.RepaymentSource;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "cooperative_loan_repayments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CoopLoanRepayment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "loan_id") private CooperativeLoan loan;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private RepaymentSource source;
    @Column(length = 7) private String period;
    @Column(name = "paid_on", nullable = false) private LocalDate paidOn;
    @Column(name = "payroll_run_id") private Long payrollRunId;
    @Column(length = 255) private String note;
    @Column(name = "recorded_by") private String recordedBy;
}
