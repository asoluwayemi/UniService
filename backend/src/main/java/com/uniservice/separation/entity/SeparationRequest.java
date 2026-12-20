package com.uniservice.separation.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "separation_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SeparationRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(name = "separation_type", nullable = false, length = 30) private SeparationType separationType;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private SeparationStatus status = SeparationStatus.SUBMITTED;
    @Column(length = 2000) private String reason;
    @Column(name = "last_working_day", nullable = false) private LocalDate lastWorkingDay;
    @Column(name = "initiated_by_hr", nullable = false) private boolean initiatedByHr;
    @Column(name = "reviewed_by") private String reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "review_comment", length = 1000) private String reviewComment;
    @Column(name = "exit_interview_notes", length = 4000) private String exitInterviewNotes;
    @Column(name = "settlement_amount", precision = 14, scale = 2) private BigDecimal settlementAmount;
    @Column(name = "settlement_notes", length = 2000) private String settlementNotes;
    @Column(name = "completed_by") private String completedBy;
    @Column(name = "completed_at") private Instant completedAt;
}
