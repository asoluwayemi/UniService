package com.uniservice.benefits.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "benefit_plans")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BenefitPlan extends BaseEntity {
    @Column(nullable = false, unique = true, length = 100) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "benefit_type", nullable = false, length = 30) private BenefitType benefitType;
    @Column(length = 150) private String provider;
    @Column(length = 1000) private String description;
    /** Deducted from the staff member's pay each month. */
    @Column(name = "employee_monthly_cost", nullable = false, precision = 14, scale = 2) private BigDecimal employeeMonthlyCost;
    /** Paid by the university on top of pay each month. */
    @Column(name = "employer_monthly_cost", nullable = false, precision = 14, scale = 2) private BigDecimal employerMonthlyCost;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
