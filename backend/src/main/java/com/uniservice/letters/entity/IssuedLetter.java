package com.uniservice.letters.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** A letter as it was issued. The text is frozen: later changes to the template or staff record do not alter it. */
@Entity
@Table(name = "issued_letters")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class IssuedLetter extends BaseEntity {
    @Column(name = "reference_no", nullable = false, length = 60, unique = true) private String referenceNo;
    @Column(name = "verification_code", nullable = false, length = 20, unique = true) private String verificationCode;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "template_id") private LetterTemplate template;
    @Column(nullable = false, length = 200) private String heading;
    @Column(length = 500) private String addressee;
    @Column(nullable = false, columnDefinition = "TEXT") private String body;
    @Column(nullable = false, length = 60) private String closing;
    @Column(name = "signatory_name", nullable = false, length = 150) private String signatoryName;
    @Column(name = "signatory_title", nullable = false, length = 150) private String signatoryTitle;
    @Column(name = "issued_by", nullable = false) private String issuedBy;
    @Column(name = "issued_at", nullable = false) private Instant issuedAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "revoked_by") private String revokedBy;
    @Column(name = "revoke_reason", length = 500) private String revokeReason;

    public boolean isRevoked() { return revokedAt != null; }
}
