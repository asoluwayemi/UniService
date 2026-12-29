package com.uniservice.engagements.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Days (daily-paid) or sessions (per-session) worked on an engagement in one month, as entered by HR. */
@Entity
@Table(name = "staff_engagement_work")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EngagementWork extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "engagement_id") private Engagement engagement;
    /** YYYY-MM */
    @Column(nullable = false, length = 7) private String period;
    @Column(nullable = false, precision = 6, scale = 2) private BigDecimal units;
    @Column(length = 500) private String note;
}
