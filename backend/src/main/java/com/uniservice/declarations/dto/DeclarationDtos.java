package com.uniservice.declarations.dto;

import com.uniservice.declarations.entity.DeclarationStatus;
import com.uniservice.declarations.entity.PeriodStatus;
import com.uniservice.declarations.entity.ReviewStatus;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class DeclarationDtos {
    private DeclarationDtos() {}

    // ---- what a staff member declares ----

    public enum PropertyKind { LAND, HOUSE, BUILDING, OTHER }
    public enum Ownership { SOLE, JOINT, FAMILY, COMPANY }
    public enum AccountType { SAVINGS, CURRENT, DOMICILIARY, FIXED_DEPOSIT, OTHER }
    public enum LiabilityKind { MORTGAGE, BANK_LOAN, COOPERATIVE_LOAN, PERSONAL_LOAN, OTHER }
    public enum InterestKind { EMPLOYMENT, DIRECTORSHIP, CONSULTANCY, PARTNERSHIP, BUSINESS, OTHER }

    public record PropertyAsset(
            @NotNull PropertyKind kind,
            @NotBlank @Size(max = 300) String location,
            @Size(max = 500) String description,
            Ownership ownership,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal estimatedValue,
            @Min(1900) @Max(2100) Integer yearAcquired) {}

    public record VehicleAsset(
            @NotBlank @Size(max = 200) String makeAndModel,
            @Min(1900) @Max(2100) Integer year,
            @Size(max = 30) String registrationNumber,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal estimatedValue) {}

    public record ShareHolding(
            @NotBlank @Size(max = 200) String company,
            @Size(max = 100) String holding,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal estimatedValue) {}

    /** Type and bank only. There is deliberately no account-number field. */
    public record BankAccount(
            @NotNull AccountType accountType,
            @NotBlank @Size(max = 150) String bankName) {}

    public record Liability(
            @NotNull LiabilityKind kind,
            @NotBlank @Size(max = 200) String creditor,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal amountOutstanding) {}

    public record OutsideInterest(
            @NotNull InterestKind kind,
            @NotBlank @Size(max = 200) String organisation,
            @Size(max = 200) String role,
            boolean paid) {}

    public record Gift(
            @NotBlank @Size(max = 300) String description,
            @NotBlank @Size(max = 200) String giver,
            LocalDate receivedOn,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal estimatedValue) {}

    public record RelativeOnStaff(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 100) String relationship,
            @Size(max = 200) String unit) {}

    public record SupplierInterest(
            @NotBlank @Size(max = 200) String supplier,
            @NotBlank @Size(max = 500) String nature) {}

    public record DeclarationContent(
            @Valid @Size(max = 50) List<PropertyAsset> properties,
            @Valid @Size(max = 50) List<VehicleAsset> vehicles,
            @Valid @Size(max = 50) List<ShareHolding> shares,
            @Valid @Size(max = 50) List<BankAccount> bankAccounts,
            @Valid @Size(max = 50) List<Liability> liabilities,
            @Valid @Size(max = 50) List<OutsideInterest> outsideInterests,
            @Valid @Size(max = 50) List<Gift> gifts,
            @Valid @Size(max = 50) List<RelativeOnStaff> relativesOnStaff,
            @Valid @Size(max = 50) List<SupplierInterest> supplierInterests,
            @Size(max = 2000) String otherConflicts) {

        public DeclarationContent {
            properties = properties == null ? List.of() : List.copyOf(properties);
            vehicles = vehicles == null ? List.of() : List.copyOf(vehicles);
            shares = shares == null ? List.of() : List.copyOf(shares);
            bankAccounts = bankAccounts == null ? List.of() : List.copyOf(bankAccounts);
            liabilities = liabilities == null ? List.of() : List.copyOf(liabilities);
            outsideInterests = outsideInterests == null ? List.of() : List.copyOf(outsideInterests);
            gifts = gifts == null ? List.of() : List.copyOf(gifts);
            relativesOnStaff = relativesOnStaff == null ? List.of() : List.copyOf(relativesOnStaff);
            supplierInterests = supplierInterests == null ? List.of() : List.copyOf(supplierInterests);
            otherConflicts = otherConflicts == null || otherConflicts.isBlank() ? null : otherConflicts.trim();
        }

        public static DeclarationContent empty() {
            return new DeclarationContent(null, null, null, null, null, null, null, null, null, null);
        }
    }

    public record SaveDraft(@NotNull @Valid DeclarationContent content) {}

    public record SubmitDeclaration(@NotNull @Valid DeclarationContent content, boolean confirmed) {}

    // ---- staff views ----

    /** Where the staff member stands for a period. */
    public enum MyStatus { NOT_STARTED, DRAFT, SUBMITTED, AMENDING }

    public record MyPeriod(Long id, String title, String instructions, LocalDate opensOn, LocalDate deadline,
                           BigDecimal giftThreshold, boolean open, boolean pastDeadline, MyStatus status,
                           Instant submittedAt, int submittedVersions, boolean late) {}

    public record VersionSummary(Long id, int version, DeclarationStatus status, Instant submittedAt, boolean late) {}

    /** The staff member's own declaration for a period: the version being edited, or the latest submitted. */
    public record MyDeclaration(MyPeriod period, Long declarationId, int version, DeclarationStatus status,
                                boolean editable, DeclarationContent content, List<VersionSummary> versions) {}

    // ---- compliance ----

    public record PeriodRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 5000) String instructions,
            List<StaffCategory> categories,
            @NotNull LocalDate opensOn,
            @NotNull LocalDate deadline,
            @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal giftThreshold) {}

    public record Counts(int audience, int submitted, int late, int notSubmitted, int reviewed, int followUp) {}

    public record ManagedPeriod(Long id, String title, String instructions, List<StaffCategory> categories,
                                String audienceLabel, LocalDate opensOn, LocalDate deadline, BigDecimal giftThreshold,
                                PeriodStatus status, boolean live, boolean pastDeadline, Counts counts) {}

    /** Compliance status of one staff member: no declaration content here. */
    public enum ComplianceStatus { SUBMITTED, LATE, NOT_SUBMITTED }

    public record ComplianceRow(Long staffProfileId, String staffName, String staffNumber, String unitName,
                                ComplianceStatus status, Long declarationId, Integer version, Instant submittedAt,
                                boolean draftStarted, ReviewStatus reviewStatus, String reviewNote, String reviewedBy) {}

    public record Compliance(ManagedPeriod period, List<ComplianceRow> rows) {}

    /** A declaration opened by a reviewer. */
    public record DeclarationView(Long id, Long periodId, String periodTitle, BigDecimal giftThreshold,
                                  Long staffProfileId, String staffName, String staffNumber, String unitName,
                                  int version, DeclarationStatus status, Instant submittedAt, boolean late,
                                  ReviewStatus reviewStatus, String reviewNote, Instant reviewedAt, String reviewedBy,
                                  DeclarationContent content, List<VersionSummary> versions) {}

    public record ReviewRequest(@Size(max = 1000) String note) {}

    public record FlagRequest(@NotBlank @Size(max = 1000) String note) {}
}
