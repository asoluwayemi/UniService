package com.uniservice.discipline.dto;

import com.uniservice.discipline.entity.*;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;

public final class DisciplineDtos {
    private DisciplineDtos() {}

    // ---- disciplinary cases ----

    public record OpenCaseRequest(
            @NotNull CaseCategory category, @NotBlank @Size(max = 4000) String allegation,
            @NotNull LocalDate incidentDate, @NotNull LocalDate responseDueDate) {}

    /** The staff member's written reply to a query, or their appeal. */
    public record StatementRequest(@NotBlank @Size(max = 4000) String text) {}

    public record HearingRequest(@NotNull LocalDate hearingDate, @NotBlank @Size(max = 500) String panel) {}

    public record DecisionRequest(
            @NotNull CaseOutcome outcome, @Size(max = 4000) String outcomeNotes, @Size(max = 4000) String hearingNotes,
            LocalDate suspensionStart, LocalDate suspensionEnd) {}

    public record AppealDecisionRequest(@NotNull AppealOutcome outcome, @Size(max = 2000) String notes) {}

    public record CommentRequest(@Size(max = 1000) String comment) {}

    public record CaseResponse(
            Long id, Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
            CaseCategory category, CaseStatus status, String allegation, LocalDate incidentDate, LocalDate responseDueDate,
            String staffResponse, Instant respondedAt, LocalDate hearingDate, String panel, String hearingNotes,
            CaseOutcome outcome, String outcomeNotes, LocalDate suspensionStart, LocalDate suspensionEnd,
            String decidedBy, Instant decidedAt, LocalDate appealDeadline, boolean canAppeal,
            String appealText, Instant appealedAt, AppealOutcome appealOutcome, String appealNotes,
            String closedBy, Instant closedAt, Instant openedAt, String openedBy) {}

    // ---- grievances ----

    public record GrievanceRequest(
            @NotNull GrievanceCategory category, @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 4000) String description, @Size(max = 200) String againstParty, boolean confidential) {}

    public record AssignRequest(@Size(max = 255) String assignedTo) {}

    public record ResolutionRequest(@NotBlank @Size(max = 4000) String resolution) {}

    public record GrievanceResponse(
            Long id, Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
            GrievanceCategory category, GrievanceStatus status, String subject, String description, String againstParty,
            boolean confidential, String assignedTo, String resolution, String resolvedBy, Instant resolvedAt,
            Instant submittedAt) {}
}
