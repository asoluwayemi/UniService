package com.uniservice.benefits.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** A staff member's Retirement Savings Account with their Pension Fund Administrator, or their exemption. */
@Entity
@Table(name = "pension_accounts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PensionAccount extends BaseEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false, unique = true)
    private StaffProfile staffProfile;
    @Column(name = "pfa_name", length = 150) private String pfaName;
    @Column(name = "rsa_pin", length = 30) private String rsaPin;
    @Column(nullable = false) private boolean exempt;
    @Column(name = "exemption_reason", length = 500) private String exemptionReason;
}
