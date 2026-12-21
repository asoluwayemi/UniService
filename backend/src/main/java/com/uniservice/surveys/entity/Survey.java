package com.uniservice.surveys.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A staff survey or quick poll. The audience follows the announcement rules: no units and no category means everyone,
 * units include their sub-units, and a category narrows it to academic or non-academic staff.
 */
@Entity
@Table(name = "surveys")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Survey extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(columnDefinition = "TEXT") private String description;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private SurveyKind kind;
    @Enumerated(EnumType.STRING) @Column(name = "audience_category", length = 20) private StaffCategory audienceCategory;
    @Column(nullable = false) private boolean anonymous;
    @Column(name = "opens_on", nullable = false) private LocalDate opensOn;
    @Column(name = "closes_on", nullable = false) private LocalDate closesOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private SurveyStatus status = SurveyStatus.DRAFT;
    @Column(name = "published_at") private Instant publishedAt;
    @Column(name = "published_by") private String publishedBy;
    @Column(name = "closed_at") private Instant closedAt;
    @Column(name = "closed_by") private String closedBy;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "survey_units",
            joinColumns = @JoinColumn(name = "survey_id"),
            inverseJoinColumns = @JoinColumn(name = "org_unit_id"))
    @Builder.Default
    private Set<OrgUnit> units = new HashSet<>();

    @OneToMany(mappedBy = "survey", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Builder.Default
    private List<SurveyQuestion> questions = new ArrayList<>();

    /** Published, not closed early, and today falls between the open and close dates. */
    public boolean isOpenOn(LocalDate day) {
        return status == SurveyStatus.PUBLISHED && !opensOn.isAfter(day) && !closesOn.isBefore(day);
    }
}
