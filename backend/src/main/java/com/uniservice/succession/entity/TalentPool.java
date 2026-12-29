package com.uniservice.succession.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** A group of staff being prepared for leadership, such as "Future HODs". */
@Entity
@Table(name = "succession_talent_pools")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TalentPool extends BaseEntity {
    @Column(nullable = false, length = 120, unique = true) private String name;
    @Column(length = 1000) private String description;
}
