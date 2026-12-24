package com.uniservice.retirement.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/**
 * A retirement milestone notice already sent (or skipped because a later one was due), so that each milestone goes out
 * once for each retirement date. A corrected retirement date starts the milestones again.
 */
@Entity
@Table(name = "retirement_notices")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RetirementNotice extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Column(name = "retirement_date", nullable = false) private LocalDate retirementDate;
    @Column(name = "months_before", nullable = false) private int monthsBefore;
    /** False when the milestone was passed over because a nearer one was due at the same time. */
    @Column(nullable = false) private boolean sent;
}
