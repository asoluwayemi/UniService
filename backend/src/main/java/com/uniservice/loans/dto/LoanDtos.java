package com.uniservice.loans.dto;

import com.uniservice.loans.entity.LoanKind;
import com.uniservice.loans.entity.LoanStatus;
import com.uniservice.loans.entity.RepaymentSource;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class LoanDtos {
    private LoanDtos() {}

    private static final String PERIOD = "\\d{4}-(0[1-9]|1[0-2])";

    public record RepaymentResponse(Long id, BigDecimal amount, RepaymentSource source, String period, LocalDate paidOn,
                                    String note, String recordedBy) {}

    /** {@code endPeriod} is the projected last deduction month for an active loan. */
    public record LoanResponse(Long id, Long staffProfileId, String staffName, String staffNumber, LoanKind kind,
                               String kindLabel, LoanStatus status, BigDecimal principal, BigDecimal interestRate,
                               BigDecimal totalRepayable, int months, BigDecimal installment, String startPeriod,
                               String endPeriod, BigDecimal repaid, BigDecimal outstanding, String purpose,
                               String decisionComment, String decidedBy, Instant decidedAt, Instant createdAt,
                               List<RepaymentResponse> repayments) {}

    public record DeductionResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String name,
                                    BigDecimal monthlyAmount, String startPeriod, String endPeriod, boolean current,
                                    String note) {}

    /**
     * What the staff member can still borrow. {@code monthlyBasic} is null when their grade has no salary scale,
     * in which case payroll cannot deduct and no loan can be requested.
     */
    public record Limits(BigDecimal monthlyBasic, BigDecimal maxMonthlyRepayment, BigDecimal committedMonthly,
                         BigDecimal availableMonthly, BigDecimal maxAdvance, int advanceMaxMonths,
                         BigDecimal maxLoan, int loanMaxMonths) {}

    public record MyLoans(List<LoanResponse> loans, List<DeductionResponse> deductions, Limits limits) {}

    public record ApplyRequest(
            @NotNull LoanKind kind,
            @NotNull @DecimalMin(value = "1.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @Min(1) @Max(120) int months,
            @NotBlank @Size(max = 1000) String purpose) {}

    public record ApproveRequest(
            @NotBlank @Pattern(regexp = PERIOD, message = "must be a month like 2027-01") String startPeriod,
            @NotNull @DecimalMin("0.00") @Digits(integer = 3, fraction = 2) BigDecimal interestRate,
            @Min(1) @Max(120) Integer months,
            @Size(max = 1000) String comment) {}

    public record RejectRequest(@NotBlank @Size(max = 1000) String comment) {}

    public record PaymentRequest(
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate paidOn,
            @Size(max = 500) String note) {}

    public record DeductionRequest(
            @NotNull Long staffProfileId,
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal monthlyAmount,
            @NotBlank @Pattern(regexp = PERIOD, message = "must be a month like 2027-01") String startPeriod,
            @Pattern(regexp = PERIOD, message = "must be a month like 2027-01") String endPeriod,
            @Size(max = 500) String note) {}

    public record StaffOption(Long staffProfileId, String staffName, String staffNumber) {}

    public record StopRequest(@NotBlank @Pattern(regexp = PERIOD, message = "must be a month like 2027-01") String lastPeriod) {}
}
