package com.uniservice.retirement.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One ticked (or uploaded) item on a staff member's pre-retirement checklist. Items not yet touched have no row. */
@Entity
@Table(name = "retirement_checklist_entries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RetirementChecklistEntry extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) private ChecklistItem item;
    @Column(nullable = false) private boolean done;
    @Column(name = "done_at") private Instant doneAt;
    /** The uploaded copy, kept with the staff member's documents. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "staff_document_id")
    private StaffDocument document;
}
