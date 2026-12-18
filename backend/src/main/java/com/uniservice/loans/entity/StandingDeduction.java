package com.uniservice.loans.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** A fixed monthly deduction with no balance, such as cooperative savings or union dues. */
@Entity
@Table(name = "standing_deductions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StandingDeduction extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Column(nullable = false, length = 100) private String name;
    @Column(name = "monthly_amount", nullable = false) private BigDecimal monthlyAmount;
    @Column(name = "start_period", nullable = false, length = 7) private String startPeriod;
    /** Last month deducted (yyyy-MM); null while it continues. */
    @Column(name = "end_period", length = 7) private String endPeriod;
    @Column(length = 500) private String note;
}
