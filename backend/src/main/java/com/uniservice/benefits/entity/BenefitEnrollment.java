package com.uniservice.benefits.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.YearMonth;

@Entity
@Table(name = "benefit_enrollments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BenefitEnrollment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "plan_id", nullable = false) private BenefitPlan plan;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false) private StaffProfile staffProfile;
    @Column(nullable = false) @Builder.Default private int dependants = 0;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    /** Null while the cover continues. */
    @Column(name = "end_date") private LocalDate endDate;

    /** Whether the cover runs for at least part of the given month. */
    public boolean coversAnyOf(YearMonth month) {
        return !startDate.isAfter(month.atEndOfMonth()) && (endDate == null || !endDate.isBefore(month.atDay(1)));
    }

    public boolean activeOn(LocalDate day) {
        return !startDate.isAfter(day) && (endDate == null || !endDate.isBefore(day));
    }
}
