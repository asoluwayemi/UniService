package com.uniservice.awards.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The award presented to one member of staff for reaching one service milestone. */
@Entity
@Table(name = "long_service_awards",
        uniqueConstraints = @UniqueConstraint(name = "uq_long_service_award", columnNames = {"staff_profile_id", "milestone_years"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LongServiceAward extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "milestone_years", nullable = false) private int milestoneYears;
    @Column(name = "service_start_date", nullable = false) private LocalDate serviceStartDate;
    @Column(name = "milestone_date", nullable = false) private LocalDate milestoneDate;
    @Column(name = "date_presented", nullable = false) private LocalDate datePresented;
    @Enumerated(EnumType.STRING) @Column(name = "award_type", nullable = false, length = 20) private AwardType awardType;
    @Column(length = 300) private String description;
    @Column(name = "cash_amount", precision = 14, scale = 2) private BigDecimal cashAmount;
    @Column(name = "ceremony_name", length = 200) private String ceremonyName;
    @Column(length = 1000) private String notes;
    @Column(name = "signatory_name", nullable = false, length = 150) private String signatoryName;
    @Column(name = "signatory_title", nullable = false, length = 150) private String signatoryTitle;
    @Column(name = "recorded_by", nullable = false) private String recordedBy;
}
