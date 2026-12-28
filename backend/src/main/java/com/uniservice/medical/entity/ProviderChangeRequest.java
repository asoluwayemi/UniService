package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** A member asking to move to another primary provider, for HR to approve. */
@Entity
@Table(name = "provider_change_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProviderChangeRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "enrolment_id") private HealthInsuranceEnrolment enrolment;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "from_provider_id") private HealthProvider fromProvider;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "to_provider_id") private HealthProvider toProvider;
    @Column(nullable = false, length = 500) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ProviderChangeStatus status = ProviderChangeStatus.PENDING;
    @Column(name = "decision_comment", length = 500) private String decisionComment;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
}
