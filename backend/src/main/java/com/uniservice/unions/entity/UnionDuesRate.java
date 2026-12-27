package com.uniservice.unions.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.payroll.entity.CalcMode;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** A union's dues rule from a payroll month on, until a later rate takes over. Rates are added, not edited, so history stays. */
@Entity
@Table(name = "union_dues_rates")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UnionDuesRate extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "union_id") private StaffUnion union;
    @Enumerated(EnumType.STRING) @Column(name = "calc_mode", nullable = false, length = 20) private CalcMode calcMode;
    /** A percentage of monthly basic (1 = 1%) or a fixed monthly amount, depending on calcMode. */
    @Column(nullable = false, precision = 14, scale = 4) private BigDecimal rate;
    /** yyyy-MM */
    @Column(name = "effective_from", nullable = false, length = 7) private String effectiveFrom;
    @Column(length = 255) private String note;
}
