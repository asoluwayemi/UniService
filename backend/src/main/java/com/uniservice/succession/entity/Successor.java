package com.uniservice.succession.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** A staff member nominated to take over a key post, with how ready they are. */
@Entity
@Table(name = "succession_successors")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Successor extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "key_post_id", nullable = false) private KeyPost keyPost;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false) private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Readiness readiness;
    @Column(length = 1000) private String notes;
}
