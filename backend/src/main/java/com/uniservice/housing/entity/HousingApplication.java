package com.uniservice.housing.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A staff member's request for quarters; on the waiting list while WAITING. Preferences left empty mean "any". */
@Entity
@Table(name = "housing_applications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HousingApplication extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(name = "preferred_type", length = 20) private UnitType preferredType;
    @Column(name = "preferred_estate", length = 100) private String preferredEstate;
    @Column(length = 1000) private String reason;
    @Column(name = "applied_on", nullable = false) private LocalDate appliedOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ApplicationStatus status = ApplicationStatus.WAITING;
    @Column(name = "closed_on") private LocalDate closedOn;
    @Column(name = "closed_note", length = 500) private String closedNote;
}
