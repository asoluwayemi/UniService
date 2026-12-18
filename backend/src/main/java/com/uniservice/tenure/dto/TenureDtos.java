package com.uniservice.tenure.dto;

import com.uniservice.tenure.entity.TenureEventType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TenureDtos {
    private TenureDtos() {}

    /** A staff member with a date coming up (probation end, contract end or retirement). */
    public record TenureRow(Long staffProfileId, String staffName, String staffNumber, String designation,
                            String orgUnitName, LocalDate dueDate, String basis, long daysLeft, boolean overdue,
                            boolean estimated, boolean exitCaseOpen) {}

    public record TenureOverview(int horizonMonths, List<TenureRow> probation, List<TenureRow> contracts,
                                 List<TenureRow> retirements) {}

    public record TenureEventResponse(Long id, TenureEventType eventType, String label, LocalDate previousDate,
                                      LocalDate newDate, String comment, String recordedBy, Instant createdAt) {}

    public record TenureSummary(Long staffProfileId, String employmentType, LocalDate dateOfHire,
                                LocalDate serviceStartDate, LocalDate probationEndDate, boolean probationEstimated,
                                LocalDate confirmedOn, LocalDate contractEndDate, LocalDate retirementDate,
                                String retirementBasis, List<TenureEventResponse> events) {}

    public record ConfirmRequest(@NotNull LocalDate effectiveDate, @Size(max = 1000) String comment) {}

    public record NewDateRequest(@NotNull LocalDate newDate, @Size(max = 1000) String comment) {}

    /** Counts for the dashboard panel. */
    public record TenureCounts(long probationDue, long contractsEnding, long retirementsWithoutExit) {}
}
