package com.uniservice.sabbatical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One progress report filed while away; {@code periodNo} is the 1-based report it answers. */
@Entity
@Table(name = "sabbatical_progress_reports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SabbaticalProgressReport extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "application_id") private SabbaticalApplication application;
    @Column(name = "period_no", nullable = false) private int periodNo;
    @Column(nullable = false, length = 4000) private String summary;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "document_id") private StoredDocument document;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "host_report_document_id") private StoredDocument hostReportDocument;
    @Column(name = "submitted_at", nullable = false) private Instant submittedAt;
}
