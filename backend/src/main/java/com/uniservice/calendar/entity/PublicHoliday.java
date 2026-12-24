package com.uniservice.calendar.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * A day nobody (or nobody in the listed units) is expected to work. With no units it applies to the whole university;
 * units include their sub-units. {@code fixedDate} marks days that fall on the same date every year, which is what
 * "copy last year's list" carries forward.
 */
@Entity
@Table(name = "public_holidays")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PublicHoliday extends BaseEntity {
    @Column(name = "holiday_date", nullable = false) private LocalDate holidayDate;
    @Column(nullable = false, length = 150) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "holiday_type", nullable = false, length = 30) private HolidayType type;
    @Column(name = "fixed_date", nullable = false) private boolean fixedDate;
    @Column(length = 500) private String notes;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "public_holiday_units",
            joinColumns = @JoinColumn(name = "public_holiday_id"),
            inverseJoinColumns = @JoinColumn(name = "org_unit_id"))
    @Builder.Default
    private Set<OrgUnit> units = new HashSet<>();
}
