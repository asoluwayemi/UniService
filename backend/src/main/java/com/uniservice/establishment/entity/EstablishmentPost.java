package com.uniservice.establishment.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

/** Approved number of posts for one rank (designation) in one department or unit. */
@Entity
@Table(name = "establishment_posts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EstablishmentPost extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "org_unit_id", nullable = false)
    private OrgUnit orgUnit;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private StaffCategory category;
    @Column(nullable = false, length = 150) private String designation;
    @Column(name = "grade_level") private Integer gradeLevel;
    @Column(name = "approved_count", nullable = false) private int approvedCount;
    @Column(length = 1000) private String notes;
}
