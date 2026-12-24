package com.uniservice.housing.dto;

import com.uniservice.housing.entity.*;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class HousingDtos {

    private HousingDtos() {}

    // ---- units ----

    public record UnitRequest(
            @NotBlank @Size(max = 100) String estate,
            @Size(max = 50) String block,
            @NotBlank @Size(max = 30) String unitNumber,
            @NotNull UnitType unitType,
            @Min(1) @Max(17) Integer minGrade,
            @Min(1) @Max(17) Integer maxGrade,
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal monthlyRent,
            UnitStatus status,
            @Size(max = 1000) String notes) {}

    public record Occupant(Long allocationId, Long staffProfileId, String staffName, String staffNumber, LocalDate occupiedOn) {}

    public record UnitResponse(Long id, String estate, String block, String unitNumber, String address, UnitType unitType,
                               Integer minGrade, Integer maxGrade, BigDecimal monthlyRent, UnitStatus status, String notes,
                               Occupant occupant) {}

    // ---- applications and the waiting list ----

    public record ApplicationRequest(UnitType preferredType, @Size(max = 100) String preferredEstate, @Size(max = 1000) String reason) {}

    public record RemoveRequest(@NotBlank @Size(max = 500) String note) {}

    /** One place on the waiting list, with the points that put it there. */
    public record WaitingEntry(Long applicationId, int position, Long staffProfileId, String staffName, String staffNumber,
                               Integer gradeLevel, int yearsOfService, int monthsOnList, int gradePoints, int servicePoints,
                               int waitingPoints, int points, UnitType preferredType, String preferredEstate, String reason,
                               LocalDate appliedOn) {}

    public record WaitingList(String pointsRule, List<WaitingEntry> entries) {}

    public record ApplicationResponse(Long id, ApplicationStatus status, UnitType preferredType, String preferredEstate,
                                      String reason, LocalDate appliedOn, LocalDate closedOn, String closedNote) {}

    // ---- allocations ----

    public record AllocateRequest(@NotNull Long unitId, @NotNull Long applicationId, @NotNull LocalDate occupiedOn,
                                  @Size(max = 2000) String inventoryNote) {}

    /** {@code unitStatus} is what becomes of the unit: VACANT (default) or UNDER_REPAIR. */
    public record VacateRequest(@NotNull LocalDate vacatedOn, @NotBlank @Size(max = 1000) String condition,
                                @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal damagesCharge,
                                UnitStatus unitStatus) {}

    public record AllocationResponse(Long id, Long unitId, String address, UnitType unitType, BigDecimal monthlyRent,
                                     Long staffProfileId, String staffName, String staffNumber, LocalDate occupiedOn,
                                     String inventoryNote, String allocatedBy, LocalDate vacatedOn, String vacateCondition,
                                     BigDecimal damagesCharge, String vacatedBy) {}

    public record RentChargeResponse(String period, BigDecimal amount, String address) {}

    // ---- maintenance ----

    public record MaintenanceInput(@NotNull MaintenanceCategory category, @NotBlank @Size(max = 2000) String description,
                                   @NotNull MaintenanceUrgency urgency) {}

    public record MaintenanceUpdate(@NotNull MaintenanceStatus status, LocalDate scheduledFor, @Size(max = 1000) String note) {}

    public record MaintenanceResponse(Long id, Long allocationId, String address, Long staffProfileId, String staffName,
                                      String staffNumber, MaintenanceCategory category, String description,
                                      MaintenanceUrgency urgency, boolean hasPhoto, MaintenanceStatus status,
                                      LocalDate scheduledFor, String officerNote, LocalDate completedOn, Instant reportedAt) {}

    // ---- pages ----

    public record MyHousing(ApplicationResponse application, WaitingEntry standing, int waitingCount, String pointsRule,
                            AllocationResponse current, List<AllocationResponse> past, List<MaintenanceResponse> maintenance,
                            List<RentChargeResponse> rentCharges) {}

    public record Summary(int totalUnits, int vacant, int allocated, int underRepair, int condemned, int occupancyPercent,
                          int waiting, int openMaintenance, BigDecimal monthlyRentRoll) {}
}
