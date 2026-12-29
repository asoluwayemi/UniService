package com.uniservice.onboarding.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "onboarding_template_tasks")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OnboardingTemplateTask extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "template_id", nullable = false)
    private OnboardingTemplate template;
    @Column(nullable = false, length = 200) private String title;
    @Column(length = 1000) private String description;
    @Enumerated(EnumType.STRING) @Column(name = "owner_type", nullable = false, length = 20) private OwnerType ownerType;
    /** Set when {@link #ownerType} is UNIT. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "owner_unit_id") private OrgUnit ownerUnit;
    /** Days after the resumption date by which the task should be done. */
    @Column(name = "due_offset_days", nullable = false) private int dueOffsetDays;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
}
