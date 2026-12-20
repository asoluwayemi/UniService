package com.uniservice.idcards.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** A staff member asking HR for a card, optionally with a new photo for HR to approve. */
@Entity
@Table(name = "id_card_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class IdCardRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private IdCardRequestReason reason;
    @Column(length = 500) private String note;
    @Basic(fetch = FetchType.LAZY) @Column(columnDefinition = "bytea") private byte[] photo;
    @Column(name = "photo_content_type", length = 40) private String photoContentType;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private IdCardRequestStatus status = IdCardRequestStatus.REQUESTED;
    @Column(name = "decision_comment", length = 500) private String decisionComment;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "issued_card_id") private IdCard issuedCard;

    public boolean hasPhoto() { return photo != null && photo.length > 0; }
}
