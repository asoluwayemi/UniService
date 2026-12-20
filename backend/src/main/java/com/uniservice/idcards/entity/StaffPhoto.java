package com.uniservice.idcards.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** The passport photo HR has approved for a staff member, used on their ID card. */
@Entity
@Table(name = "staff_photos")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StaffPhoto extends BaseEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Basic(fetch = FetchType.LAZY) @Column(nullable = false, columnDefinition = "bytea") private byte[] photo;
    @Column(name = "content_type", nullable = false, length = 40) private String contentType;
}
