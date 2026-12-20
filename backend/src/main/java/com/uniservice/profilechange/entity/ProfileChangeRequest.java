package com.uniservice.profilechange.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "profile_change_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProfileChangeRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "requested_by_user_id", nullable = false)
    private User requestedBy;
    @Enumerated(EnumType.STRING) @Column(name = "change_type", nullable = false, length = 30) private ChangeType changeType;
    /** JSON object of field name to requested value. */
    @Column(name = "requested_values", nullable = false, length = 2000) private String requestedValues;
    /** JSON object of the same fields as they were just before approval; empty until then. */
    @Column(name = "previous_values", length = 2000) private String previousValues;
    @Column(nullable = false, length = 1000) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private ChangeStatus status = ChangeStatus.PENDING;
    @Column(name = "reviewed_by") private String reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "review_comment", length = 1000) private String reviewComment;
}
