package com.uniservice.verification.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * A staff verification (headcount) exercise. The audience follows the announcement rules: no units and no category
 * means every serving staff member, units include their sub-units, and a category narrows it.
 */
@Entity
@Table(name = "verification_exercises")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VerificationExercise extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(columnDefinition = "TEXT") private String instructions;
    @Enumerated(EnumType.STRING) @Column(name = "audience_category", length = 20) private StaffCategory audienceCategory;
    @Column(name = "opens_on", nullable = false) private LocalDate opensOn;
    @Column(name = "closes_on", nullable = false) private LocalDate closesOn;
    @Column(name = "required_documents", length = 300) private String requiredDocuments;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ExerciseStatus status = ExerciseStatus.DRAFT;
    @Column(name = "opened_at") private Instant openedAt;
    @Column(name = "opened_by") private String openedBy;
    @Column(name = "open_notice_sent_at") private Instant openNoticeSentAt;
    @Column(name = "closing_reminder_sent_at") private Instant closingReminderSentAt;
    @Column(name = "closed_at") private Instant closedAt;
    @Column(name = "closed_by") private String closedBy;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "verification_exercise_units",
            joinColumns = @JoinColumn(name = "exercise_id"),
            inverseJoinColumns = @JoinColumn(name = "org_unit_id"))
    @Builder.Default
    private Set<OrgUnit> units = new HashSet<>();

    /** Open and its start date has come; staff can submit (late, once the close date has passed). */
    public boolean isLiveOn(LocalDate day) {
        return status == ExerciseStatus.OPEN && !opensOn.isAfter(day);
    }

    /** The close date has passed. */
    public boolean isPastCloseOn(LocalDate day) {
        return closesOn.isBefore(day);
    }

    public List<DocumentType> requiredDocumentTypes() {
        if (requiredDocuments == null || requiredDocuments.isBlank()) return List.of();
        return Arrays.stream(requiredDocuments.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(DocumentType::valueOf).toList();
    }

    public void setRequiredDocumentTypes(Collection<DocumentType> types) {
        requiredDocuments = types == null || types.isEmpty() ? null
                : types.stream().distinct().sorted().map(Enum::name).reduce((a, b) -> a + "," + b).orElse(null);
    }
}
