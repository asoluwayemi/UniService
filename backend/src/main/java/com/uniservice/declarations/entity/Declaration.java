package com.uniservice.declarations.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * One version of a staff member's declaration for a period. {@code content} is the JSON of what they declared. Once
 * submitted a version is never changed again (only its review fields); amending makes the next version.
 */
@Entity
@Table(name = "declarations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Declaration extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "period_id", nullable = false)
    private DeclarationPeriod period;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Column(nullable = false) private int version;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private DeclarationStatus status = DeclarationStatus.DRAFT;
    @Column(nullable = false, columnDefinition = "TEXT") private String content;
    @Column(nullable = false) private boolean confirmed;
    @Column(name = "submitted_at") private Instant submittedAt;
    @Column(nullable = false) private boolean late;
    @Enumerated(EnumType.STRING) @Column(name = "review_status", nullable = false, length = 20) @Builder.Default
    private ReviewStatus reviewStatus = ReviewStatus.PENDING;
    @Column(name = "review_note", length = 1000) private String reviewNote;
    @Column(name = "reviewed_at") private Instant reviewedAt;
    @Column(name = "reviewed_by") private String reviewedBy;
}
