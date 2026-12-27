package com.uniservice.research.dto;

import com.uniservice.research.entity.FunderType;
import com.uniservice.research.entity.GrantReportKind;
import com.uniservice.research.entity.GrantStatus;
import com.uniservice.research.entity.InvestigatorRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ResearchDtos {
    private ResearchDtos() {}

    // ---- publications ----

    /** One author in order; {@code staffProfileId} links a university staff member. */
    public record AuthorInput(String name, Long staffProfileId) {}

    public record PublicationInput(
            @NotBlank(message = "Choose the type of publication") String category,
            @NotBlank(message = "The title is required") String title,
            @NotNull(message = "The year is required") Integer year,
            @Valid List<AuthorInput> authors,
            String venue, String volume, String issue, String pages, String doi, String url, String documentUrl,
            boolean indexedScopus, boolean indexedWos, String indexedOther) {}

    public record AuthorView(int position, String name, Long staffProfileId, String staffName) {}

    public record PublicationView(
            Long id, String category, String title, List<AuthorView> authors, String venue, Integer year, String volume,
            String issue, String pages, String doi, String url, String documentUrl,
            boolean indexedScopus, boolean indexedWos, String indexedOther,
            boolean verified, Instant verifiedAt, String verifiedByName,
            boolean showOnProfile, Long ownerId, String ownerName, String department, boolean recordedByMe) {}

    public record ImportRow(int index, PublicationInput publication, boolean duplicate, String duplicateReason, List<String> problems) {}

    public record ImportPreview(String format, List<ImportRow> rows, int duplicates) {}

    public record ImportSave(@Valid List<PublicationInput> publications) {}

    public record ImportResult(int saved, int skipped, List<String> skippedTitles) {}

    public record Visibility(boolean show) {}

    public record VerifyInput(boolean verified) {}

    public record PromotionOutput(LocalDate since, int count, int indexed, List<PublicationView> publications) {}

    // ---- grants ----

    public record GrantInput(
            @NotBlank(message = "The title is required") String title,
            @NotBlank(message = "The funder is required") String funder,
            @NotNull(message = "Choose the type of funder") FunderType funderType,
            @NotNull(message = "The amount is required") BigDecimal amount,
            @NotBlank(message = "The currency is required") String currency,
            BigDecimal rateToNaira,
            LocalDate startDate, LocalDate endDate,
            @NotNull(message = "Choose the status") GrantStatus status,
            @NotNull(message = "Choose your role on the grant") InvestigatorRole myRole,
            Long piStaffProfileId, String externalPiName, List<Long> coInvestigatorIds, String description) {}

    public record InvestigatorView(Long staffProfileId, String name, InvestigatorRole role) {}

    /** {@code state}: SUBMITTED, OVERDUE, DUE (within the notice period) or UPCOMING. */
    public record ReportView(Long id, GrantReportKind kind, LocalDate dueDate, String state, Instant submittedAt, String summary,
                             boolean hasDocument) {}

    public record GrantView(
            Long id, String title, String funder, FunderType funderType, BigDecimal amount, String currency,
            BigDecimal rateToNaira, BigDecimal amountNaira, LocalDate startDate, LocalDate endDate, GrantStatus status,
            String piName, String externalPiName, String description, Long recordedById, String recordedByName,
            String department, List<InvestigatorView> investigators, List<ReportView> reports,
            boolean canEdit, boolean reportingLead, InvestigatorRole myRole) {}

    public record ReportDateInput(@NotNull(message = "Choose the kind of report") GrantReportKind kind,
                                  @NotNull(message = "The due date is required") LocalDate dueDate) {}

    // ---- research office ----

    public record TotalRow(String key, int count, BigDecimal naira) {}

    public record CurrencyTotal(String currency, int count, BigDecimal amount, BigDecimal naira) {}

    public record GrantTotals(Integer year, int count, BigDecimal totalNaira, List<TotalRow> byFunder, List<TotalRow> byFunderType,
                              List<TotalRow> byDepartment, List<TotalRow> byYear, List<CurrencyTotal> byCurrency) {}

    public record StatRow(String department, Long staffProfileId, String staffName, int year, int count, int indexed) {}

    public record PublicationStats(int total, int verified, int indexed, double indexedShare, List<Integer> years,
                                   List<StatRow> byDepartment, List<StatRow> byStaff) {}

    public record StaffOption(Long id, String name, String staffNumber, String department) {}
}
