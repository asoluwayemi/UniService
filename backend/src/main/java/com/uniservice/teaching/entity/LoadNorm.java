package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** One teaching-load setting: the weekly hours of a rank, or HEAD_REDUCTION / UNDERLOAD_MARGIN. */
@Entity
@Table(name = "teaching_load_norms")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LoadNorm extends BaseEntity {
    @Column(name = "norm_key", nullable = false, length = 30, unique = true) private String key;
    @Column(nullable = false) private int hours;
}
