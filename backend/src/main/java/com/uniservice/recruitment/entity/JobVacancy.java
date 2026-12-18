package com.uniservice.recruitment.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "job_vacancies")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class JobVacancy extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(length = 4000) private String description;
    @Column(length = 4000) private String requirements;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private StaffCategory category;
    @Enumerated(EnumType.STRING) @Column(name = "employment_type", nullable = false, length = 20)
    private EmploymentType employmentType;
    @Column(nullable = false) @Builder.Default private int positions = 1;
    @Column(name = "closing_date") private LocalDate closingDate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private VacancyStatus status = VacancyStatus.DRAFT;
    /** The approved establishment post this vacancy fills, if any. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "establishment_post_id")
    private com.uniservice.establishment.entity.EstablishmentPost establishmentPost;
}
