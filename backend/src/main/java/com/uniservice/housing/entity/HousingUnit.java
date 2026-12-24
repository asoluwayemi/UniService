package com.uniservice.housing.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** One unit of university quarters. A grade bound left empty means no limit on that side. */
@Entity
@Table(name = "housing_units")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HousingUnit extends BaseEntity {
    @Column(nullable = false, length = 100) private String estate;
    @Column(length = 50) private String block;
    @Column(name = "unit_number", nullable = false, length = 30) private String unitNumber;
    @Enumerated(EnumType.STRING) @Column(name = "unit_type", nullable = false, length = 20) private UnitType unitType;
    @Column(name = "min_grade") private Integer minGrade;
    @Column(name = "max_grade") private Integer maxGrade;
    @Column(name = "monthly_rent", nullable = false, precision = 14, scale = 2) private BigDecimal monthlyRent;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private UnitStatus status = UnitStatus.VACANT;
    @Column(length = 1000) private String notes;

    /** "Unit 3, Block A, Staff Quarters Estate". */
    public String address() {
        StringBuilder s = new StringBuilder("Unit ").append(unitNumber);
        if (block != null && !block.isBlank()) s.append(", Block ").append(block);
        return s.append(", ").append(estate).toString();
    }

    /** Whether a staff member on this grade level may be allocated the unit. */
    public boolean eligible(Integer gradeLevel) {
        if (minGrade == null && maxGrade == null) return true;
        if (gradeLevel == null) return false;
        return (minGrade == null || gradeLevel >= minGrade) && (maxGrade == null || gradeLevel <= maxGrade);
    }
}
