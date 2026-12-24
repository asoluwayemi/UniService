package com.uniservice.housing.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A staff member's occupation of a unit; current until {@code vacatedOn} is set. */
@Entity
@Table(name = "housing_allocations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HousingAllocation extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "unit_id") private HousingUnit unit;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "application_id") private HousingApplication application;
    @Column(name = "occupied_on", nullable = false) private LocalDate occupiedOn;
    @Column(name = "inventory_note", length = 2000) private String inventoryNote;
    @Column(name = "allocated_by", nullable = false) private String allocatedBy;
    @Column(name = "vacated_on") private LocalDate vacatedOn;
    @Column(name = "vacate_condition", length = 1000) private String vacateCondition;
    @Column(name = "damages_charge", precision = 14, scale = 2) private BigDecimal damagesCharge;
    @Column(name = "vacated_by") private String vacatedBy;

    public boolean isCurrent() { return vacatedOn == null; }

    /**
     * Rent is due for a month when the staff member still occupies the unit at the end of it: moving in mid-month
     * pays for that month, vacating before the last day does not.
     */
    public boolean occupiesAtEndOf(java.time.YearMonth period) {
        LocalDate end = period.atEndOfMonth();
        return !occupiedOn.isAfter(end) && (vacatedOn == null || !vacatedOn.isBefore(end));
    }
}
