package com.uniservice.payroll.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "payslip_lines")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PayslipLine extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "payslip_id", nullable = false) private Payslip payslip;
    @Column(nullable = false, length = 100) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "component_type", nullable = false, length = 20) private ComponentType componentType;
    @Column(nullable = false) private BigDecimal amount;
    /** Set by the module that added the line, e.g. LOAN:12, so it can act on it when the run is finalized. */
    @Column(length = 50) private String reference;
}
