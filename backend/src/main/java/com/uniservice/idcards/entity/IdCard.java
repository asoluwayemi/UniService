package com.uniservice.idcards.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** One printed ID card. Its details and photo are copied at issue, so later record changes do not alter it. */
@Entity
@Table(name = "id_cards")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class IdCard extends BaseEntity {
    @Column(name = "card_number", nullable = false, unique = true, length = 60) private String cardNumber;
    @Column(name = "verification_code", nullable = false, unique = true, length = 20) private String verificationCode;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "staff_name", nullable = false, length = 200) private String staffName;
    @Column(name = "staff_number", nullable = false, length = 50) private String staffNumber;
    @Column(length = 150) private String designation;
    @Column(name = "unit_name", length = 150) private String unitName;
    @Enumerated(EnumType.STRING) @Column(length = 20) private StaffCategory category;
    @Basic(fetch = FetchType.LAZY) @Column(nullable = false, columnDefinition = "bytea") private byte[] photo;
    @Column(name = "issued_on", nullable = false) private LocalDate issuedOn;
    @Column(name = "expires_on", nullable = false) private LocalDate expiresOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private IdCardStatus status = IdCardStatus.ACTIVE;
    @Column(name = "issued_by", nullable = false) private String issuedBy;
    @Column(name = "ended_at") private Instant endedAt;
    @Column(name = "ended_by") private String endedBy;
    @Column(name = "end_reason", length = 500) private String endReason;

    public boolean isValidOn(LocalDate day) {
        return status == IdCardStatus.ACTIVE && !expiresOn.isBefore(day);
    }
}
