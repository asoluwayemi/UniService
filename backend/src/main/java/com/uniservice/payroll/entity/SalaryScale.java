package com.uniservice.payroll.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "salary_scales")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SalaryScale extends BaseEntity {
    @Column(name = "grade_level", nullable = false) private int gradeLevel;
    @Column(name = "grade_step", nullable = false) private int gradeStep;
    @Column(name = "annual_basic", nullable = false, precision = 14, scale = 2) private BigDecimal annualBasic;
}
