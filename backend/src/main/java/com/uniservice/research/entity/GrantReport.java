package com.uniservice.research.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

/** A report the research office asked for on an awarded grant; {@code submittedAt} is set once the PI files it. */
@Entity
@Table(name = "research_grant_reports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GrantReport extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "grant_id") private ResearchGrant grant;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) private GrantReportKind kind;
    @Column(name = "due_date", nullable = false) private LocalDate dueDate;
    @Column(length = 4000) private String summary;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "document_id") private StoredDocument document;
    @Column(name = "submitted_at") private Instant submittedAt;

    public boolean isSubmitted() { return submittedAt != null; }
}
