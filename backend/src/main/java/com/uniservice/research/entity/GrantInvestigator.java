package com.uniservice.research.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "research_grant_investigators")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GrantInvestigator extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "grant_id") private ResearchGrant grant;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private InvestigatorRole role;
}
