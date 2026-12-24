package com.uniservice.overtime.dto;

import com.uniservice.overtime.entity.OvertimeDayType;
import com.uniservice.overtime.entity.OvertimeStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class OvertimeDtos {
    private OvertimeDtos() {}

    /**
     * Either a start and end time, or a number of hours. A day listed as a public holiday on the work calendar is paid
     * at the holiday rate on its own; {@code publicHoliday} is an override for a holiday that is not (yet) listed.
     */
    public record ClaimRequest(@NotNull LocalDate workDate, LocalTime startTime, LocalTime endTime,
                               @DecimalMin("0.25") @DecimalMax("24") BigDecimal hours, boolean publicHoliday,
                               @NotBlank @Size(max = 1000) String reason) {}

    public record DecisionRequest(@Size(max = 1000) String comment) {}

    public record RejectRequest(@NotBlank @Size(max = 1000) String reason) {}

    public record SettingsRequest(@NotNull @DecimalMin("1.00") @DecimalMax("5.00") BigDecimal weekdayMultiplier,
                                  @NotNull @DecimalMin("1.00") @DecimalMax("5.00") BigDecimal weekendMultiplier,
                                  @NotNull @DecimalMin("1.00") @DecimalMax("5.00") BigDecimal holidayMultiplier,
                                  @NotNull @DecimalMin("1") @DecimalMax("200") BigDecimal monthlyCapHours,
                                  @NotNull @DecimalMin("100") @DecimalMax("300") BigDecimal standardMonthlyHours) {}

    public record Settings(BigDecimal weekdayMultiplier, BigDecimal weekendMultiplier, BigDecimal holidayMultiplier,
                           BigDecimal monthlyCapHours, BigDecimal standardMonthlyHours, String updatedBy, Instant updatedAt) {}

    /**
     * {@code estimatedAmount} is what the claim would pay at today's rates and basic pay (null when the staff member's
     * grade has no salary scale); {@code paidAmount}, {@code paidPeriod} and {@code payslipId} are set once paid.
     */
    public record ClaimResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                LocalDate workDate, LocalTime startTime, LocalTime endTime, BigDecimal hours,
                                OvertimeDayType dayType, String reason, OvertimeStatus status, BigDecimal multiplier,
                                BigDecimal estimatedAmount, String decidedBy, String decisionComment, Instant decidedAt,
                                BigDecimal paidAmount, String paidPeriod, Long payslipId, Instant createdAt) {}

    /** {@code eligible} is false for academic staff, who cannot claim overtime. */
    public record MyOvertime(boolean eligible, BigDecimal hourlyBasic, Settings settings, BigDecimal hoursThisMonth,
                             List<ClaimResponse> claims) {}

    /** Claimed hours and pay for one unit in one month of work. */
    public record UnitTotal(Long unitId, String unitName, int claims, BigDecimal pendingHours, BigDecimal approvedHours,
                            BigDecimal paidHours, BigDecimal paidAmount, BigDecimal approvedUnpaidEstimate) {}

    public record MonthlyTotals(String period, List<UnitTotal> units, BigDecimal totalHours, BigDecimal totalPaid) {}
}
