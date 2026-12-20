package com.uniservice.overtime.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "overtime_claims")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OvertimeClaim extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false) private StaffProfile staffProfile;
    @Column(name = "work_date", nullable = false) private LocalDate workDate;
    @Column(name = "start_time") private LocalTime startTime;
    @Column(name = "end_time") private LocalTime endTime;
    @Column(nullable = false) private BigDecimal hours;
    @Enumerated(EnumType.STRING) @Column(name = "day_type", nullable = false, length = 20) private OvertimeDayType dayType;
    @Column(nullable = false, length = 1000) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private OvertimeStatus status = OvertimeStatus.PENDING;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "decided_by_id") private User decidedBy;
    @Column(name = "decision_comment", length = 1000) private String decisionComment;
    @Column(name = "decided_at") private Instant decidedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "payroll_run_id") private PayrollRun payrollRun;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "payslip_id") private Payslip payslip;
    @Column(name = "paid_period", length = 7) private String paidPeriod;
    @Column(name = "paid_amount") private BigDecimal paidAmount;
    @Column(name = "paid_at") private Instant paidAt;
}
