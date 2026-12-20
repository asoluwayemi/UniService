package com.uniservice.payroll.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "payslips")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Payslip extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "run_id", nullable = false) private PayrollRun run;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false) private StaffProfile staffProfile;
    @Column(nullable = false) private BigDecimal basic;
    @Column(nullable = false) private BigDecimal gross;
    @Column(name = "total_deductions", nullable = false) private BigDecimal totalDeductions;
    @Column(nullable = false) private BigDecimal net;
    @Column(name = "pension_employee", nullable = false) @Builder.Default private BigDecimal pensionEmployee = BigDecimal.ZERO;
    @Column(name = "pension_employer", nullable = false) @Builder.Default private BigDecimal pensionEmployer = BigDecimal.ZERO;
    @Column(name = "benefits_employer", nullable = false) @Builder.Default private BigDecimal benefitsEmployer = BigDecimal.ZERO;
    @OneToMany(mappedBy = "payslip", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default private List<PayslipLine> lines = new ArrayList<>();
}
