package com.uniservice.committees.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import com.uniservice.org.entity.OrgUnit;
import java.time.LocalDate;

@Entity
@Table(name = "committees")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Committee extends BaseEntity {
    @Column(nullable = false, length = 200) private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private CommitteeType type;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(name = "terms_of_reference", columnDefinition = "TEXT") private String termsOfReference;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "secretary_profile_id") private StaffProfile secretary;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private CommitteeStatus status = CommitteeStatus.ACTIVE;
    @Column(name = "dissolved_on") private LocalDate dissolvedOn;
}
