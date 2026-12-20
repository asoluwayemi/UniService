package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** A member of staff asking to add or remove a dependant on their health insurance, for HR or medical staff to approve. */
@Entity
@Table(name = "dependant_change_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DependantChangeRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "enrolment_id") private HealthInsuranceEnrolment enrolment;
    @Enumerated(EnumType.STRING) @Column(name = "change_type", nullable = false, length = 10) private DependantChangeType changeType;
    /** The dependant to remove; empty for an addition. */
    @Column(name = "dependant_id") private Long dependantId;
    @Column(name = "full_name", nullable = false, length = 200) private String fullName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private DependantRelationship relationship;
    @Column(name = "date_of_birth") private LocalDate dateOfBirth;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private DependantChangeStatus status = DependantChangeStatus.PENDING;
    @Column(name = "decision_comment", length = 500) private String decisionComment;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
}
