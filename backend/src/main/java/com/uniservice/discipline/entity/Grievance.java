package com.uniservice.discipline.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "grievances")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Grievance extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private GrievanceCategory category;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private GrievanceStatus status = GrievanceStatus.SUBMITTED;
    @Column(nullable = false, length = 200) private String subject;
    @Column(nullable = false, length = 4000) private String description;
    @Column(name = "against_party", length = 200) private String againstParty;
    @Column(nullable = false) private boolean confidential;
    @Column(name = "assigned_to") private String assignedTo;
    @Column(length = 4000) private String resolution;
    @Column(name = "resolved_by") private String resolvedBy;
    @Column(name = "resolved_at") private Instant resolvedAt;
}
