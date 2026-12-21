package com.uniservice.separation.dto;

import com.uniservice.separation.entity.ClearanceStatus;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SeparationDtos {
    private SeparationDtos() {}

    public record SubmitSeparationRequest(
            @NotNull SeparationType separationType, @Size(max = 2000) String reason, @NotNull LocalDate lastWorkingDay) {}

    public record ReviewRequest(@Size(max = 1000) String comment) {}

    public record ClearanceUpdateRequest(@Size(max = 1000) String notes) {}

    public record CompleteSeparationRequest(
            @DecimalMin("0") BigDecimal settlementAmount, @Size(max = 2000) String settlementNotes,
            @Size(max = 4000) String exitInterviewNotes, boolean disableAccount) {}

    public record SeparationResponse(
            Long id, Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
            SeparationType separationType, SeparationStatus status, String reason, LocalDate lastWorkingDay,
            boolean initiatedByHr, Instant submittedAt, String reviewedBy, Instant reviewedAt, String reviewComment,
            String exitInterviewNotes, BigDecimal settlementAmount, String settlementNotes,
            String completedBy, Instant completedAt, int clearanceTotal, int clearanceDone) {}

    public record ClearanceTaskResponse(
            Long id, Long separationRequestId, String title, String department, ClearanceStatus status,
            String notes, String completedBy, Instant completedAt, List<String> outstandingProperty) {}
}
