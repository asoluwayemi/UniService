package com.uniservice.housing.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Rent taken through a finalized payroll run; at most one per staff member per month. */
@Entity
@Table(name = "housing_rent_charges")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RentCharge extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "allocation_id") private HousingAllocation allocation;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(nullable = false, length = 7) private String period;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(name = "payroll_run_id") private Long payrollRunId;
}
