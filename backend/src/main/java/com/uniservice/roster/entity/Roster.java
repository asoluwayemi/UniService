package com.uniservice.roster.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** A unit's duty roster for a period of up to a month. */
@Entity
@Table(name = "rosters")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Roster extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(nullable = false, length = 150) private String title;
    @Column(name = "period_start", nullable = false) private LocalDate periodStart;
    @Column(name = "period_end", nullable = false) private LocalDate periodEnd;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private RosterStatus status = RosterStatus.DRAFT;
    @Column(length = 1000) private String notes;
    @Column(name = "published_at") private Instant publishedAt;
    @Column(name = "published_by") private String publishedBy;
}
