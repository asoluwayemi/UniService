package com.uniservice.training.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "training_enrollments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TrainingEnrollment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "program_id", nullable = false)
    private TrainingProgram program;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private EnrollmentStatus status = EnrollmentStatus.REQUESTED;
    @Column(name = "nominated_by_hr", nullable = false) private boolean nominatedByHr;
    @Column(length = 1000) private String justification;
    @Column(name = "reviewed_by") private String reviewedBy;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "review_comment", length = 1000) private String reviewComment;
    @Column(name = "certificate_number", length = 100) private String certificateNumber;
    @Column(name = "attendance_recorded_by") private String attendanceRecordedBy;
    @Column(name = "attendance_recorded_at") private Instant attendanceRecordedAt;
    private Integer rating;
    @Column(length = 2000) private String feedback;
}
