package com.uniservice.discipline.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "disciplinary_cases")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DisciplinaryCase extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private CaseCategory category;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private CaseStatus status = CaseStatus.QUERY_ISSUED;
    @Column(nullable = false, length = 4000) private String allegation;
    @Column(name = "incident_date", nullable = false) private LocalDate incidentDate;
    @Column(name = "response_due_date", nullable = false) private LocalDate responseDueDate;
    @Column(name = "staff_response", length = 4000) private String staffResponse;
    @Column(name = "responded_at") private Instant respondedAt;
    @Column(name = "hearing_date") private LocalDate hearingDate;
    @Column(length = 500) private String panel;
    @Column(name = "hearing_notes", length = 4000) private String hearingNotes;
    @Enumerated(EnumType.STRING) @Column(length = 20) private CaseOutcome outcome;
    @Column(name = "outcome_notes", length = 4000) private String outcomeNotes;
    @Column(name = "suspension_start") private LocalDate suspensionStart;
    @Column(name = "suspension_end") private LocalDate suspensionEnd;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "appeal_text", length = 4000) private String appealText;
    @Column(name = "appealed_at") private Instant appealedAt;
    @Enumerated(EnumType.STRING) @Column(name = "appeal_outcome", length = 20) private AppealOutcome appealOutcome;
    @Column(name = "appeal_notes", length = 2000) private String appealNotes;
    @Column(name = "appeal_decided_by") private String appealDecidedBy;
    @Column(name = "appeal_decided_at") private Instant appealDecidedAt;
    @Column(name = "closed_by") private String closedBy;
    @Column(name = "closed_at") private Instant closedAt;
}
