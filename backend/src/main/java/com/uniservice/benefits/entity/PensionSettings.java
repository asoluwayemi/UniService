package com.uniservice.benefits.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** One row: the university's pension rates and gratuity formula. */
@Entity
@Table(name = "pension_settings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PensionSettings extends BaseEntity {
    @Column(name = "employee_rate", nullable = false, precision = 5, scale = 2) private BigDecimal employeeRate;
    @Column(name = "employer_rate", nullable = false, precision = 5, scale = 2) private BigDecimal employerRate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private PensionBasis basis;
    /** Months of basic pay per completed year of service. */
    @Column(name = "gratuity_months_per_year", nullable = false, precision = 5, scale = 2) private BigDecimal gratuityMonthsPerYear;
    @Column(name = "gratuity_min_years", nullable = false) private int gratuityMinYears;
}
