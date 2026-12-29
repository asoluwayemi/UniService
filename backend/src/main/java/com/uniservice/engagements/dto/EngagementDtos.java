package com.uniservice.engagements.dto;

import com.uniservice.engagements.entity.EngagementStatus;
import com.uniservice.engagements.entity.EngagementType;
import com.uniservice.engagements.entity.HeadRecommendation;
import com.uniservice.engagements.entity.PayBasis;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class EngagementDtos {
    private EngagementDtos() {}

    public record EngagementInput(@NotNull Long staffProfileId,
                                  @NotNull EngagementType type,
                                  @NotNull Long orgUnitId,
                                  @NotBlank @Size(max = 150) String roleTitle,
                                  @NotNull LocalDate startDate,
                                  @NotNull LocalDate endDate,
                                  @NotNull PayBasis payBasis,
                                  @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal rate,
                                  @NotBlank @Size(max = 200) String fundingSource,
                                  @Size(max = 50) String costCentre,
                                  @Size(max = 1000) String notes) {}

    /** A renewal: a new engagement for the same person. Unit, title, pay and funding default to the old one's. */
    public record RenewInput(LocalDate startDate,
                             @NotNull LocalDate endDate,
                             EngagementType type,
                             Long orgUnitId,
                             @Size(max = 150) String roleTitle,
                             PayBasis payBasis,
                             @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal rate,
                             @Size(max = 200) String fundingSource,
                             @Size(max = 50) String costCentre,
                             @Size(max = 1000) String note) {}

    public record LetExpireInput(@Size(max = 1000) String note) {}

    public record RecommendInput(@NotNull HeadRecommendation recommendation, @Size(max = 1000) String comment) {}

    public record WorkInput(@NotNull Long engagementId,
                            @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}") String period,
                            @NotNull @DecimalMin("0.00") @DecimalMax("744.00") BigDecimal units,
                            @Size(max = 500) String note) {}

    public record EngagementResponse(Long id, Long staffProfileId, String staffName, String staffNumber,
                                     EngagementType type, String typeLabel, Long orgUnitId, String orgUnitName,
                                     String roleTitle, LocalDate startDate, LocalDate endDate, PayBasis payBasis,
                                     BigDecimal rate, String fundingSource, String costCentre, EngagementStatus status,
                                     /** ACTIVE, UPCOMING (not started), RENEWED or EXPIRED */
                                     String state, long daysLeft, Long renewedFromId, Long renewedById,
                                     boolean letExpire, String decisionNote, String decidedBy, Instant decidedAt,
                                     HeadRecommendation headRecommendation, String headComment,
                                     String headRecommendedBy, Instant headRecommendedAt, String headName,
                                     boolean accessDeactivated, String notes) {}

    public record StaffOption(Long id, String name, String staffNumber, String employmentType, String unitName,
                              boolean separated) {}

    public record UnitOption(Long id, String name) {}

    public record Options(List<StaffOption> staff, List<UnitOption> units) {}

    /** One line of the monthly pay schedule. {@code unitsSource} is ENTERED, ATTENDANCE, PRORATED or MISSING. */
    public record ScheduleRow(Long engagementId, String staffName, String staffNumber, String orgUnitName,
                              EngagementType type, String roleTitle, PayBasis payBasis, BigDecimal rate,
                              BigDecimal units, String unitsSource, BigDecimal amount, String fundingSource,
                              String costCentre, String bankName, String bankAccountNumber, String note) {}

    public record Schedule(String period, List<ScheduleRow> rows, BigDecimal total, int missingEntries,
                           /** Why fixed-term monthly contracts are not sent to payroll. */
                           String payrollNote) {}

    public record CountRow(String unitName, EngagementType type, String typeLabel, long count) {}

    public record CostRow(String label, int engagements, BigDecimal amount) {}

    public record Report(LocalDate asOf, List<CountRow> activeByUnitAndType, long activeTotal,
                         List<EngagementResponse> expiring, int expiringWindowDays, String costPeriod,
                         List<CostRow> costByUnit, List<CostRow> costByFunding, BigDecimal costTotal) {}
}
