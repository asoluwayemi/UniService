package com.uniservice.engagements.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** One spell of temporary work (casual, fixed-term, visiting or consultancy) for a person on the staff register. */
@Entity
@Table(name = "staff_engagements")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Engagement extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(name = "engagement_type", nullable = false, length = 20) private EngagementType engagementType;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(name = "role_title", nullable = false, length = 150) private String roleTitle;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Enumerated(EnumType.STRING) @Column(name = "pay_basis", nullable = false, length = 20) private PayBasis payBasis;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal rate;
    @Column(name = "funding_source", nullable = false, length = 200) private String fundingSource;
    @Column(name = "cost_centre", length = 50) private String costCentre;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private EngagementStatus status = EngagementStatus.ACTIVE;
    @OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "renewed_from_id", unique = true) private Engagement renewedFrom;
    @Column(name = "let_expire", nullable = false) private boolean letExpire;
    @Column(name = "decision_note", length = 1000) private String decisionNote;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Enumerated(EnumType.STRING) @Column(name = "head_recommendation", length = 20) private HeadRecommendation headRecommendation;
    @Column(name = "head_comment", length = 1000) private String headComment;
    @Column(name = "head_recommended_by") private String headRecommendedBy;
    @Column(name = "head_recommended_at") private Instant headRecommendedAt;
    /** Set when this engagement's expiry disabled the person's access, so a later engagement can restore it. */
    @Column(name = "access_deactivated", nullable = false) private boolean accessDeactivated;
    @Column(name = "ended_at") private Instant endedAt;
    @Column(length = 1000) private String notes;
}
