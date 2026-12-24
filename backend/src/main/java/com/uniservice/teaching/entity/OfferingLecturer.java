package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** One lecturer on an offering and the percentage of its weekly hours they teach. */
@Entity
@Table(name = "teaching_offering_lecturers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OfferingLecturer extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "offering_id") private CourseOffering offering;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "share_percent", nullable = false) private int sharePercent;
}
