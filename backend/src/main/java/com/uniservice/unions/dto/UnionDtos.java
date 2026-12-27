package com.uniservice.unions.dto;

import com.uniservice.payroll.entity.CalcMode;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public final class UnionDtos {

    private UnionDtos() {}

    private static final String MONTH = "\\d{4}-(0[1-9]|1[0-2])";

    // ---- unions and rates ----

    public record UnionRequest(
            @NotBlank @Size(max = 20) @Pattern(regexp = "[A-Za-z0-9]+", message = "letters and digits only") String code,
            @NotBlank @Size(max = 150) String name,
            @NotEmpty Set<StaffCategory> categories,
            @Size(max = 255) String remittanceDetails,
            Boolean active) {}

    public record RateRequest(
            @NotNull CalcMode calcMode,
            @NotNull @DecimalMin("0.0001") @Digits(integer = 10, fraction = 4) BigDecimal rate,
            @NotBlank @Pattern(regexp = MONTH, message = "must look like 2027-03") String effectiveFrom,
            @Size(max = 255) String note) {}

    public record RateResponse(Long id, CalcMode calcMode, BigDecimal rate, String effectiveFrom, String note,
                               String description, String createdBy, Instant createdAt, boolean removable) {}

    public record UnionResponse(Long id, String code, String name, Set<StaffCategory> categories, String remittanceDetails,
                                boolean active, long members, RateResponse currentRate, List<RateResponse> rates) {}

    // ---- memberships ----

    public record MembershipResponse(Long id, Long unionId, String unionCode, String unionName, Long staffProfileId,
                                     String staffName, String staffNumber, StaffCategory category, LocalDate joinDate,
                                     LocalDate exitDate, String exitReason, String note, boolean current,
                                     BigDecimal monthlyDues, String rateDescription, String manualDeductionWarning) {}

    public record EnrolRequest(
            @NotNull Long staffProfileId,
            @NotNull Long unionId,
            @NotNull LocalDate joinDate,
            @Size(max = 255) String note) {}

    public record ExitRequest(@NotNull LocalDate exitDate, @Size(max = 255) String reason) {}

    public record JoinRequest(@NotNull Long unionId) {}

    public record LeaveRequest(@Size(max = 255) String reason) {}

    public record StaffOption(Long staffProfileId, String name, String staffNumber, StaffCategory category, String currentUnion) {}

    // ---- dues history and remittance ----

    public record DeductionResponse(Long id, String period, String unionCode, BigDecimal amount, BigDecimal basic,
                                    String rateDescription) {}

    public record UnionOption(Long id, String code, String name, String rateDescription) {}

    public record MyUnion(StaffCategory category, MembershipResponse current, List<MembershipResponse> history,
                          List<DeductionResponse> deductions, BigDecimal totalPaid, List<UnionOption> canJoin) {}

    public record RemittanceRow(String staffNumber, String staffName, BigDecimal basic, String rateDescription, BigDecimal amount) {}

    public record RemittanceUnion(Long unionId, String code, String name, String remittanceDetails, int members,
                                  BigDecimal total, List<RemittanceRow> rows) {}

    /**
     * @param status FINALIZED: what the finalized run deducted; DRAFT: what the draft run would deduct (not yet final);
     *               NONE: no payroll run for the month yet
     */
    public record Remittance(String period, String status, List<RemittanceUnion> unions, int members, BigDecimal total) {}
}
