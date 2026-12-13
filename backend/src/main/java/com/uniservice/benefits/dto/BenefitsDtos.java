package com.uniservice.benefits.dto;

import com.uniservice.benefits.entity.BenefitType;
import com.uniservice.benefits.entity.PensionBasis;
import com.uniservice.payroll.entity.RunStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class BenefitsDtos {
    private BenefitsDtos() {}

    // ---- pension settings ----

    public record SettingsRequest(
            @NotNull @DecimalMin("0") @DecimalMax("50") BigDecimal employeeRate,
            @NotNull @DecimalMin("0") @DecimalMax("50") BigDecimal employerRate,
            @NotNull PensionBasis basis,
            @NotNull @DecimalMin("0") @DecimalMax("12") BigDecimal gratuityMonthsPerYear,
            @Min(0) @Max(40) int gratuityMinYears) {}

    public record SettingsResponse(
            BigDecimal employeeRate, BigDecimal employerRate, PensionBasis basis,
            BigDecimal gratuityMonthsPerYear, int gratuityMinYears, String updatedBy) {}

    // ---- pension accounts ----

    /** HR's view: also sets an exemption (e.g. staff on a legacy defined-benefit scheme). */
    public record PensionAccountRequest(
            @Size(max = 150) String pfaName, @Size(max = 30) String rsaPin, boolean exempt, @Size(max = 500) String exemptionReason) {}

    /** The staff member's own update: PFA and RSA PIN only. */
    public record MyPensionRequest(@NotBlank @Size(max = 150) String pfaName, @NotBlank @Size(max = 30) String rsaPin) {}

    /** Every current staff member, enrolled or not. */
    public record PensionAccountResponse(
            Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
            boolean hasAccount, String pfaName, String rsaPin, boolean exempt, String exemptionReason) {}

    // ---- benefit plans and enrolments ----

    public record PlanRequest(
            @NotBlank @Size(max = 100) String name, @NotNull BenefitType benefitType, @Size(max = 150) String provider,
            @Size(max = 1000) String description, @NotNull @DecimalMin("0") BigDecimal employeeMonthlyCost,
            @NotNull @DecimalMin("0") BigDecimal employerMonthlyCost, boolean active) {}

    public record PlanResponse(
            Long id, String name, BenefitType benefitType, String provider, String description,
            BigDecimal employeeMonthlyCost, BigDecimal employerMonthlyCost, boolean active, long activeMembers) {}

    public record EnrollRequest(@NotNull Long staffProfileId, @Min(0) @Max(20) int dependants, @NotNull LocalDate startDate) {}

    public record EndEnrollmentRequest(@NotNull LocalDate endDate) {}

    public record EnrollmentResponse(
            Long id, Long planId, String planName, BenefitType benefitType, String provider,
            BigDecimal employeeMonthlyCost, BigDecimal employerMonthlyCost,
            Long staffProfileId, String staffName, String staffNumber, int dependants,
            LocalDate startDate, LocalDate endDate, boolean active) {}

    // ---- pension remittance ----

    public record RemittanceRow(
            Long staffProfileId, String staffName, String staffNumber, String pfaName, String rsaPin,
            BigDecimal employee, BigDecimal employer, BigDecimal total) {}

    public record PfaTotal(String pfaName, int staffCount, BigDecimal total) {}

    public record RemittanceResponse(
            String period, RunStatus runStatus, List<RemittanceRow> rows, List<PfaTotal> byPfa,
            BigDecimal totalEmployee, BigDecimal totalEmployer, BigDecimal total) {}

    // ---- gratuity ----

    public record GratuityResponse(
            Long staffProfileId, String staffName, LocalDate serviceStart, LocalDate asOf, int completedYears,
            BigDecimal monthlyBasic, BigDecimal monthsPerYear, int minYears, boolean eligible, BigDecimal amount) {}

    // ---- staff self service ----

    public record MyBenefitsResponse(
            PensionAccountResponse pension, BigDecimal pensionEmployeeToDate, BigDecimal pensionEmployerToDate,
            List<EnrollmentResponse> enrollments, GratuityResponse gratuity, SettingsResponse settings) {}
}
