package com.uniservice.payroll.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payroll_runs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayrollRun extends BaseEntity {
    /** yyyy-MM */
    @Column(nullable = false, unique = true, length = 7) private String period;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private RunStatus status = RunStatus.DRAFT;
    @Column(name = "staff_count", nullable = false) private int staffCount;
    @Column(name = "skipped_count", nullable = false) private int skippedCount;
    /** Staff left out because their salary is held (see PayrollHold). */
    @Column(name = "held_count", nullable = false) private int heldCount;
    /** One line per held staff member: name, staff number and the reason. */
    @Column(name = "held_staff", columnDefinition = "TEXT") private String heldStaff;
    @Column(name = "total_gross", nullable = false) @Builder.Default private BigDecimal totalGross = BigDecimal.ZERO;
    @Column(name = "total_deductions", nullable = false) @Builder.Default private BigDecimal totalDeductions = BigDecimal.ZERO;
    @Column(name = "total_net", nullable = false) @Builder.Default private BigDecimal totalNet = BigDecimal.ZERO;
    @Column(name = "finalized_by") private String finalizedBy;
    @Column(name = "finalized_at") private Instant finalizedAt;
}
