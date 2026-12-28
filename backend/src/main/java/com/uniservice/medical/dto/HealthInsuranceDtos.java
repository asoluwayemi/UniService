package com.uniservice.medical.dto;

import com.uniservice.medical.dto.MedicalDtos.DependantInput;
import com.uniservice.medical.entity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Health insurance schemes, providers, enrolments, provider changes and reports. No clinical detail is ever here. */
public final class HealthInsuranceDtos {
    private HealthInsuranceDtos() {}

    // ---- schemes and providers ----

    public record SchemeResponse(Long id, String name, InsuranceScheme schemeType, String hmoName, String plan,
                                 String description, PremiumBasis premiumBasis, BigDecimal premiumValue,
                                 BigDecimal employeeSharePercent, int maxSpouses, int maxChildren, Integer maxChildAge,
                                 int maxOtherDependants, int providerChangeMonths, LocalDate effectiveFrom,
                                 LocalDate effectiveTo, boolean active, boolean openForEnrolment, List<Long> providerIds,
                                 long members) {}

    public record SaveScheme(@NotBlank @Size(max = 150) String name, @NotNull InsuranceScheme schemeType,
                             @Size(max = 200) String hmoName, @Size(max = 100) String plan,
                             @Size(max = 1000) String description, @NotNull PremiumBasis premiumBasis,
                             @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 4) BigDecimal premiumValue,
                             @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal employeeSharePercent,
                             @Min(0) @Max(4) int maxSpouses, @Min(0) @Max(20) int maxChildren,
                             @Min(0) @Max(40) Integer maxChildAge, @Min(0) @Max(10) int maxOtherDependants,
                             @Min(0) @Max(60) int providerChangeMonths, @NotNull LocalDate effectiveFrom,
                             LocalDate effectiveTo, boolean active, @Size(max = 500) List<Long> providerIds) {}

    public record ProviderResponse(Long id, String name, ProviderType providerType, String address, String city,
                                   String phone, String accreditationCode, boolean active, List<Long> schemeIds,
                                   long members) {}

    public record SaveProvider(@NotBlank @Size(max = 200) String name, @NotNull ProviderType providerType,
                               @Size(max = 500) String address, @Size(max = 100) String city,
                               @Size(max = 50) String phone, @Size(max = 100) String accreditationCode,
                               boolean active) {}

    // ---- staff ----

    public record ProviderOption(Long id, String name, ProviderType providerType, String address, String city) {}

    /** A scheme a member may join, with what they would pay a month at their current basic pay. */
    public record SchemeOption(Long id, String name, InsuranceScheme schemeType, String hmoName, String plan,
                               String description, PremiumBasis premiumBasis, BigDecimal premiumValue,
                               BigDecimal employeeSharePercent, BigDecimal monthlyPremium, BigDecimal employeeShare,
                               int maxSpouses, int maxChildren, Integer maxChildAge, int maxOtherDependants,
                               int providerChangeMonths, List<ProviderOption> providers) {}

    public record DependantView(Long id, String fullName, DependantRelationship relationship, LocalDate dateOfBirth,
                                String cardNumber) {}

    public record EnrolmentView(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                Long schemeId, String schemeName, InsuranceScheme schemeType, String hmoName,
                                String plan, Long providerId, String providerName, LocalDate providerSince,
                                String membershipNumber, LocalDate startDate, LocalDate endDate, boolean active,
                                boolean selfEnrolled, boolean awaitingCards, List<DependantView> dependants,
                                BigDecimal monthlyPremium, BigDecimal employeeShare, BigDecimal employerShare,
                                List<String> manualDeductions) {}

    public record ProviderChangeResponse(Long id, Long enrolmentId, Long staffProfileId, String staffName,
                                         String staffNumber, String schemeName, String fromProviderName,
                                         Long toProviderId, String toProviderName, String reason,
                                         ProviderChangeStatus status, String decisionComment, Instant createdAt,
                                         Instant decidedAt) {}

    /**
     * What a member sees: their enrolment (if any), the schemes open to them and their provider-change requests.
     * {@code providerChangeFrom} is the first day they may ask to change provider; null when they may now.
     */
    public record MyInsurance(EnrolmentView enrolment, List<SchemeOption> schemes,
                              List<ProviderChangeResponse> providerRequests, List<ProviderOption> providers,
                              boolean canRequestProviderChange,
                              LocalDate providerChangeFrom) {}

    public record Enrol(@NotNull Long schemeId, @NotNull Long providerId,
                        @Valid @Size(max = 20) List<DependantInput> dependants) {}

    /** HR enrolling someone on their behalf. */
    public record AdminEnrol(@NotNull Long staffProfileId, @NotNull Long schemeId, @NotNull Long providerId,
                             LocalDate startDate, @Valid @Size(max = 20) List<DependantInput> dependants) {}

    public record ProviderChangeInput(@NotNull Long providerId, @NotBlank @Size(max = 500) String reason) {}

    // ---- HR ----

    public record DependantCard(@NotNull Long id, @Size(max = 100) String cardNumber) {}

    public record RecordCards(@Size(max = 100) String membershipNumber, @Valid @Size(max = 20) List<DependantCard> dependants) {}

    public record EndEnrolment(@NotNull LocalDate endDate) {}

    public record Decision(@Size(max = 500) String comment) {}

    // ---- reports ----

    public record GroupCount(Long id, String name, long members, long dependants) {}

    public record Summary(long staffOnPayroll, long enrolled, long notEnrolled, long awaitingCards,
                          long pendingProviderChanges, long deductionConflicts, List<GroupCount> byScheme,
                          List<GroupCount> byProvider) {}

    public record NotEnrolled(Long staffProfileId, String staffName, String staffNumber, String unitName) {}

    /** {@code deducted} is false when a manual health deduction already exists, so payroll leaves this one out. */
    public record PremiumLine(Long schemeId, String schemeName, String hmoName, Long staffProfileId, String staffNumber,
                              String staffName, int dependants, BigDecimal basic, BigDecimal premium,
                              BigDecimal employeeShare, BigDecimal employerShare, boolean deducted) {}

    public record SchemeTotal(Long schemeId, String schemeName, String hmoName, long members, long lives,
                              BigDecimal premium, BigDecimal employeeShare, BigDecimal employerShare) {}

    public record PremiumSchedule(String period, List<PremiumLine> lines, List<SchemeTotal> totals) {}

    public record DeductionConflict(Long enrolmentId, Long staffProfileId, String staffName, String staffNumber,
                                    String schemeName, List<String> manualDeductions) {}
}
