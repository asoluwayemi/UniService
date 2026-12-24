package com.uniservice.staffimport.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One uploaded staff file: its preview counts and, once imported, what was actually saved. */
@Entity
@Table(name = "staff_imports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StaffImport extends BaseEntity {
    @Column(name = "file_name", nullable = false, length = 255) private String fileName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private StaffImportStatus status;
    @Enumerated(EnumType.STRING) @Column(length = 20) private StaffImportMode mode;
    @Column(name = "total_rows", nullable = false) private int totalRows;
    @Column(name = "new_rows", nullable = false) private int newRows;
    @Column(name = "update_rows", nullable = false) private int updateRows;
    @Column(name = "unchanged_rows", nullable = false) private int unchangedRows;
    @Column(name = "error_rows", nullable = false) private int errorRows;
    @Column(name = "created_count", nullable = false) private int createdCount;
    @Column(name = "updated_count", nullable = false) private int updatedCount;
    @Column(name = "skipped_count", nullable = false) private int skippedCount;
    @Column(name = "links_sent", nullable = false) private int linksSent;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "uploaded_by_id") private User uploadedBy;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "imported_by_id") private User importedBy;
    @Column(name = "imported_at") private Instant importedAt;
    /** The uploaded file, kept only while the upload waits to be imported or discarded. */
    @Basic(fetch = FetchType.LAZY) @Column(name = "file_content", columnDefinition = "bytea") private byte[] fileContent;
    @Column(name = "error_report", columnDefinition = "text") private String errorReport;
}
