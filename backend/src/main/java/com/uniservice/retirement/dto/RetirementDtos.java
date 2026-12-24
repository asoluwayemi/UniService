package com.uniservice.retirement.dto;

import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class RetirementDtos {
    private RetirementDtos() {}

    /**
     * The statutory retirement date and the countdown to it. {@code retirementDate} is null when the staff member has no
     * statutory retirement (contract or adjunct) or a date is missing; {@code missing} then says why.
     */
    public record RetirementInfo(
            LocalDate retirementDate, String basis, String basisLabel, String rule, boolean professorial,
            LocalDate dateOfBirth, LocalDate serviceStart, LocalDate byAge, LocalDate byService,
            int yearsLeft, int monthsLeft, int totalMonthsLeft, long daysLeft, boolean pastDue, String missing) {}

    /** The staff member's Retirement Savings Account, as recorded under Pension & Benefits. */
    public record PensionAccountView(boolean hasAccount, String pfaName, String rsaPin, boolean exempt, String exemptionReason) {}

    public record YearTotal(int year, BigDecimal employee, BigDecimal employer, BigDecimal total) {}

    /** Contributory Pension Scheme deductions taken through payroll (finalised payslips only). */
    public record ContributionSummary(
            BigDecimal employeeRate, BigDecimal employerRate, String basis,
            BigDecimal employeeToDate, BigDecimal employerToDate, BigDecimal totalToDate, int monthsContributed,
            String firstPeriod, String lastPeriod, BigDecimal lastMonthlyContribution, List<YearTotal> byYear) {}

    /**
     * An estimate of the RSA balance at retirement. Starts from the statement balance the staff member entered, or from
     * contributions to date (which leaves out any returns already earned), adds the latest monthly contribution every
     * month and grows at the assumed yearly return. Salary changes, fees and actual fund performance are not modelled.
     */
    public record Projection(
            BigDecimal annualReturnPercent, BigDecimal startingBalance, boolean balanceFromStatement,
            int monthsToRetirement, BigDecimal monthlyContribution, BigDecimal futureContributions,
            BigDecimal projectedBalance, String note) {}

    public record ChecklistEntryView(
            String item, String label, String hint, boolean done, Instant doneAt, Long documentId, String documentName) {}

    /** "My retirement", and the same view of one staff member for HR. */
    public record RetirementSummary(
            Long staffProfileId, String staffName, String staffNumber, RetirementInfo retirement,
            PensionAccountView pension, ContributionSummary contributions, Projection projection,
            List<ChecklistEntryView> checklist, int checklistDone, String exitStatus, Long exitId) {}

    public record ChecklistUpdateRequest(boolean done) {}

    /** HR opens the retirement exit case; the last working day defaults to the retirement date (or today if past). */
    public record StartCaseRequest(LocalDate lastWorkingDay, @Size(max = 2000) String reason) {}

    public record RetirementRow(
            Long staffProfileId, String staffName, String staffNumber, String designation, Long orgUnitId,
            String orgUnitName, StaffCategory category, LocalDate dateOfBirth, LocalDate serviceStart,
            LocalDate retirementDate, String basisLabel, boolean professorial, long daysLeft, int totalMonthsLeft,
            boolean pastDue, String exitStatus, Long exitId, int checklistDone, int checklistTotal, boolean canStartCase) {}

    /** Staff retiring within the horizon, soonest first; staff already past their date who are still serving come first. */
    public record RetirementsAhead(int months, List<RetirementRow> rows, int pastDue, int missingDates) {}
}
