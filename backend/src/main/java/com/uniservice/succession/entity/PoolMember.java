package com.uniservice.succession.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "succession_pool_members")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PoolMember extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "pool_id", nullable = false) private TalentPool pool;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false) private StaffProfile staffProfile;
    @Column(length = 1000) private String notes;
    @Column(name = "added_on", nullable = false) private LocalDate addedOn;
}
