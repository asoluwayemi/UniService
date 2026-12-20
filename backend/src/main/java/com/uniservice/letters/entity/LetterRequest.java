package com.uniservice.letters.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** A staff member asking HR for a self-service letter. */
@Entity
@Table(name = "letter_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LetterRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "template_id") private LetterTemplate template;
    @Column(nullable = false, length = 500) private String purpose;
    @Column(length = 500) private String addressee;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private LetterRequestStatus status = LetterRequestStatus.REQUESTED;
    @Column(name = "decision_comment", length = 500) private String decisionComment;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "issued_letter_id") private IssuedLetter issuedLetter;
}
