package com.uniservice.travel.dto;

import com.uniservice.travel.entity.CostCategory;
import com.uniservice.travel.entity.TransportMode;
import com.uniservice.travel.entity.TravelPurpose;
import com.uniservice.travel.entity.TravelStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TravelDtos {
    private TravelDtos() {}

    public record CostLineInput(@NotNull CostCategory category, @Size(max = 200) String description,
                                @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

    public record TravelInput(@NotNull TravelPurpose purpose,
                              @NotBlank @Size(max = 1000) String purposeDetails,
                              @NotBlank @Size(max = 200) String destination,
                              boolean international,
                              @NotNull LocalDate departureDate,
                              @NotNull LocalDate returnDate,
                              @NotNull TransportMode transportMode,
                              @NotBlank @Size(max = 200) String fundingSource,
                              @NotEmpty @Size(max = 20) List<@Valid CostLineInput> costLines) {}

    /** Approve with {@code amount} (defaults to the amount asked for) or reject with {@code comment} as the reason. */
    public record Decision(boolean approve, @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
                           @Size(max = 1000) String comment) {}

    public record CostLine(CostCategory category, String description, BigDecimal amount) {}

    public record FileInfo(String fileName, long sizeBytes) {}

    /** A stretch of the traveller's approved leave that overlaps the trip. */
    public record LeaveOverlap(Long leaveId, String leaveType, LocalDate startDate, LocalDate endDate) {}

    public record TravelResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                 TravelPurpose purpose, String purposeDetails, String destination, boolean international,
                                 LocalDate departureDate, LocalDate returnDate, int days, TransportMode transportMode,
                                 String fundingSource, BigDecimal estimatedCost, List<CostLine> costLines,
                                 FileInfo supportingDocument, TravelStatus status, String headApproverName,
                                 String headDecidedBy, Instant headDecidedAt, BigDecimal headAmount, String headComment,
                                 String finalDecidedBy, Instant finalDecidedAt, BigDecimal approvedAmount,
                                 String finalComment, Instant createdAt, Instant withdrawnAt,
                                 LocalDate reportDueDate, boolean reportOverdue, String reportSummary,
                                 BigDecimal reportActualCost, FileInfo reportDocument, Instant reportSubmittedAt,
                                 List<LeaveOverlap> leaveOverlaps) {}

    public record Totals(int count, BigDecimal estimated, BigDecimal approved, BigDecimal actual) {}

    public record ManageList(List<TravelResponse> requests, Totals totals) {}

    public record UnitOption(Long id, String name) {}
}
