package com.uniservice.overtime.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** The overtime rates and monthly cap HR sets. There is one row. */
@Entity
@Table(name = "overtime_settings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OvertimeSettings extends BaseEntity {
    /** Multiples of the hourly basic pay. */
    @Column(name = "weekday_multiplier", nullable = false) private BigDecimal weekdayMultiplier;
    @Column(name = "weekend_multiplier", nullable = false) private BigDecimal weekendMultiplier;
    @Column(name = "holiday_multiplier", nullable = false) private BigDecimal holidayMultiplier;
    /** Most hours one staff member may claim for work in one calendar month. */
    @Column(name = "monthly_cap_hours", nullable = false) private BigDecimal monthlyCapHours;
    /** Monthly basic pay divided by this is the hourly basic pay. */
    @Column(name = "standard_monthly_hours", nullable = false) private BigDecimal standardMonthlyHours;

    public BigDecimal multiplierFor(OvertimeDayType type) {
        return switch (type) {
            case WEEKDAY -> weekdayMultiplier;
            case WEEKEND -> weekendMultiplier;
            case PUBLIC_HOLIDAY -> holidayMultiplier;
        };
    }
}
