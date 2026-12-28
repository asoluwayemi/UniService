package com.uniservice.onboarding.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/** A set of onboarding tasks and a welcome pack, matched to new hires by staff category and employment type. */
@Entity
@Table(name = "onboarding_templates")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OnboardingTemplate extends BaseEntity {
    @Column(nullable = false, length = 150) private String name;
    @Column(length = 1000) private String description;
    /** Null means any category. */
    @Enumerated(EnumType.STRING) @Column(name = "staff_category", length = 20) private StaffCategory staffCategory;
    /** Null means any employment type. */
    @Enumerated(EnumType.STRING) @Column(name = "employment_type", length = 20) private EmploymentType employmentType;
    @Column(name = "welcome_message", length = 4000) private String welcomeMessage;
    @Column(nullable = false) @Builder.Default private boolean active = true;

    @OneToMany(mappedBy = "template", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @Builder.Default
    private List<OnboardingTemplateTask> tasks = new ArrayList<>();

    @OneToMany(mappedBy = "template", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @Builder.Default
    private List<OnboardingPackItem> packItems = new ArrayList<>();
}
