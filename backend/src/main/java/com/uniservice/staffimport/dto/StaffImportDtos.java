package com.uniservice.staffimport.dto;

import com.uniservice.staffimport.entity.StaffImport;
import com.uniservice.staffimport.entity.StaffImportMode;
import com.uniservice.staffimport.entity.StaffImportStatus;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class StaffImportDtos {
    private StaffImportDtos() {}

    public record CellProblem(String column, String message) {}

    public record PreviewRow(int rowNumber, String staffNumber, String name, String action,
                             List<String> changes, List<CellProblem> errors) {}

    public record Preview(Long id, String fileName, int totalRows, int newRows, int updateRows, int unchangedRows,
                          int errorRows, List<String> ignoredColumns, boolean setPasswordLinksAvailable,
                          List<PreviewRow> rows) {}

    public record ApplyRequest(@NotNull StaffImportMode mode) {}

    public record Summary(Long id, String fileName, StaffImportStatus status, StaffImportMode mode,
                          int totalRows, int newRows, int updateRows, int unchangedRows, int errorRows,
                          int createdCount, int updatedCount, int skippedCount, int linksSent,
                          String uploadedBy, Instant uploadedAt, String importedBy, Instant importedAt,
                          boolean hasErrorReport) {
        public static Summary from(StaffImport i) {
            return new Summary(i.getId(), i.getFileName(), i.getStatus(), i.getMode(),
                    i.getTotalRows(), i.getNewRows(), i.getUpdateRows(), i.getUnchangedRows(), i.getErrorRows(),
                    i.getCreatedCount(), i.getUpdatedCount(), i.getSkippedCount(), i.getLinksSent(),
                    name(i.getUploadedBy()), i.getCreatedAt(), name(i.getImportedBy()), i.getImportedAt(),
                    i.getErrorRows() > 0 && i.getErrorReport() != null);
        }

        private static String name(com.uniservice.auth.entity.User u) {
            return u == null ? null : (u.getFirstName() + " " + u.getLastName()).trim();
        }
    }
}
