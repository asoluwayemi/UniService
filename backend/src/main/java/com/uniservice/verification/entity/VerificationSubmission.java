package com.uniservice.verification.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One staff member's answer to a verification exercise. Resubmitting after a query updates the same row. */
@Entity
@Table(name = "verification_submissions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VerificationSubmission extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "exercise_id", nullable = false)
    private VerificationExercise exercise;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private SubmissionStatus status = SubmissionStatus.SUBMITTED;
    @Column(name = "submitted_at", nullable = false) private Instant submittedAt;
    /** JSON of the details as shown to the staff member when they submitted. */
    @Column(name = "confirmed_details", length = 2000) private String confirmedDetails;
    /** JSON of the details the staff member said are wrong, field to the correct value. */
    @Column(length = 2000) private String corrections;
    @Column(name = "change_request_ids", length = 300) private String changeRequestIds;
    @Column(name = "documents_confirmed", nullable = false) private boolean documentsConfirmed;
    @Column(name = "missing_documents", length = 300) private String missingDocuments;
    @Column(name = "staff_note", length = 1000) private String staffNote;
    @Column(name = "query_note", length = 1000) private String queryNote;
    @Column(name = "queried_at") private Instant queriedAt;
    @Column(name = "queried_by") private String queriedBy;
    @Column(name = "accepted_at") private Instant acceptedAt;
    @Column(name = "accepted_by") private String acceptedBy;
}
