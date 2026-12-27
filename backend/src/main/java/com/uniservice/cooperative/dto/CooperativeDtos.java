package com.uniservice.cooperative.dto;

import com.uniservice.cooperative.entity.*;
import com.uniservice.loans.entity.RepaymentSource;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class CooperativeDtos {

    private CooperativeDtos() {}

    private static final String MONTH = "\\d{4}-(0[1-9]|1[0-2])";

    // ---- societies ----

    public record SocietyRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 60) String registrationNumber,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal monthlyMinimum,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal entranceFee,
            @NotNull @DecimalMin("0.00") @DecimalMax("20.00") @Digits(integer = 3, fraction = 2) BigDecimal loanMultiple,
            @NotNull @Min(1) @Max(120) Integer maxLoanMonths,
            @NotNull @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal loanInterestRate,
            @NotNull @Min(0) @Max(5) Integer guarantorsRequired,
            Boolean active) {}

    public record SocietyResponse(Long id, String name, String registrationNumber, BigDecimal monthlyMinimum,
                                  BigDecimal entranceFee, BigDecimal loanMultiple, int maxLoanMonths,
                                  BigDecimal loanInterestRate, int guarantorsRequired, boolean active, long members) {}

    // ---- membership ----

    public record JoinRequest(@NotNull Long societyId,
                              @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal monthlyAmount) {}

    public record DecisionRequest(@Size(max = 500) String note) {}

    public record DeclineRequest(@NotBlank @Size(max = 500) String note) {}

    public record MembershipResponse(Long id, Long societyId, String societyName, Long staffProfileId, String staffName,
                                     String staffNumber, MembershipStatus status, BigDecimal monthlyAmount,
                                     BigDecimal currentMonthlyAmount, LocalDate appliedOn, String startPeriod,
                                     BigDecimal balance, boolean entranceFeePaid, BigDecimal entranceFee,
                                     BigDecimal loanOutstanding, String decidedBy, Instant decidedAt, String decisionNote,
                                     /** Set when a manually entered standing deduction looks like it is for the same savings. */
                                     String standingDeductionWarning) {}

    public record StatementLine(Long id, LocalDate date, String period, EntryType type, String description,
                                BigDecimal amount, BigDecimal balance) {}

    // ---- member requests ----

    public record ChangeAmountRequest(@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal monthlyAmount,
                                      @Size(max = 500) String reason) {}

    public record WithdrawalRequest(@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
                                    @NotBlank @Size(max = 500) String reason) {}

    public record PaymentRequest(@NotNull LocalDate paidOn, @NotBlank @Size(max = 100) String reference) {}

    public record RequestResponse(Long id, Long membershipId, String societyName, Long staffProfileId, String staffName,
                                  String staffNumber, RequestKind kind, BigDecimal amount, String reason,
                                  RequestStatus status, String effectivePeriod, String decidedBy, Instant decidedAt,
                                  String decisionNote, LocalDate paidOn, String paymentReference, Instant createdAt) {}

    // ---- loans ----

    public record LoanApplication(@NotNull @DecimalMin("1.00") @Digits(integer = 12, fraction = 2) BigDecimal amount,
                                  @NotNull @Min(1) @Max(120) Integer months,
                                  @NotBlank @Size(max = 500) String purpose,
                                  @NotNull List<Long> guarantorMembershipIds) {}

    public record GuarantorAnswer(@NotNull Boolean accept, @Size(max = 500) String note) {}

    public record GuarantorResponse(Long id, Long membershipId, String staffName, String staffNumber,
                                    GuarantorStatus status, Instant respondedAt, String note) {}

    public record ScheduleLine(String period, BigDecimal amount, BigDecimal paid, boolean settled) {}

    public record RepaymentResponse(Long id, BigDecimal amount, RepaymentSource source, String period, LocalDate paidOn, String note) {}

    public record LoanResponse(Long id, Long membershipId, String societyName, Long staffProfileId, String staffName,
                               String staffNumber, CoopLoanStatus status, BigDecimal principal, BigDecimal interestRate,
                               BigDecimal totalRepayable, int months, BigDecimal installment, String startPeriod,
                               String purpose, BigDecimal repaid, BigDecimal outstanding, String decidedBy,
                               Instant decidedAt, String decisionNote, Instant createdAt,
                               List<GuarantorResponse> guarantors, List<ScheduleLine> schedule,
                               List<RepaymentResponse> repayments) {}

    /** A guarantee another member has asked of the signed-in member. */
    public record GuaranteeAsk(Long guarantorId, Long loanId, String societyName, String borrowerName,
                               BigDecimal principal, int months, String purpose, Instant askedAt) {}

    /** What a member may borrow now, worked out from the society's rules. */
    public record LoanLimit(BigDecimal balance, BigDecimal multiple, BigDecimal outstanding, BigDecimal available,
                            int maxMonths, BigDecimal interestRate, int guarantorsRequired) {}

    public record MemberOption(Long membershipId, String staffName, String staffNumber) {}

    public record MembershipDetail(MembershipResponse membership, List<StatementLine> statement,
                                   List<LoanResponse> loans, List<RequestResponse> requests, LoanLimit loanLimit,
                                   BigDecimal withdrawable, List<MemberOption> possibleGuarantors) {}

    public record MyCooperative(List<SocietyResponse> societies, List<MembershipDetail> memberships,
                                List<GuaranteeAsk> guaranteeAsks) {}

    // ---- officer ----

    public record ContributionRow(String period, Long membershipId, String societyName, String staffNumber,
                                  String staffName, BigDecimal savings, BigDecimal entranceFee,
                                  BigDecimal loanRepayment, BigDecimal total) {}

    public record Contributions(String period, Long societyId, List<ContributionRow> rows, BigDecimal totalSavings,
                                BigDecimal totalEntranceFees, BigDecimal totalLoanRepayments, BigDecimal total) {}

    public static final String PERIOD_PATTERN = MONTH;
}
