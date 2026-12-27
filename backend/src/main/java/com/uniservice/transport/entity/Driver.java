package com.uniservice.transport.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A staff member who drives university vehicles. */
@Entity
@Table(name = "transport_drivers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Driver extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", unique = true) private StaffProfile staffProfile;
    @Column(name = "licence_number", nullable = false, length = 40) private String licenceNumber;
    @Column(name = "licence_expiry", nullable = false) private LocalDate licenceExpiry;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
