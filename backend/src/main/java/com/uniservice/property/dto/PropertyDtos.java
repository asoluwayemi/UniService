package com.uniservice.property.dto;

import com.uniservice.property.entity.PropertyCategory;
import com.uniservice.property.entity.PropertyCondition;
import com.uniservice.property.entity.PropertyStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PropertyDtos {
    private PropertyDtos() {}

    public record ItemRequest(
            @NotBlank @Size(max = 50) String tagNumber, @NotBlank @Size(max = 150) String name,
            @NotNull PropertyCategory category, @Size(max = 100) String serialNumber,
            @Size(max = 1000) String description, @NotNull PropertyCondition condition,
            @Size(max = 150) String location, Long orgUnitId, LocalDate purchaseDate,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal purchaseValue,
            /** Null keeps the current status (a new item starts in store). Issue and return have their own actions. */
            PropertyStatus status) {}

    public record IssueRequest(
            @NotNull Long staffProfileId, @NotNull LocalDate issuedOn, @NotNull PropertyCondition conditionOut,
            LocalDate expectedReturnOn, @Size(max = 1000) String notes) {}

    /** {@code outcome} is IN_STORE (the default), UNDER_REPAIR, or LOST when the holder could not hand it back. */
    public record ReturnRequest(
            @NotNull LocalDate returnedOn, PropertyCondition conditionIn, PropertyStatus outcome,
            @Size(max = 1000) String notes) {}

    public record HolderSummary(Long assignmentId, Long staffProfileId, String staffName, String staffNumber,
                                LocalDate issuedOn, LocalDate expectedReturnOn, boolean overdue) {}

    public record ItemResponse(
            Long id, String tagNumber, String name, PropertyCategory category, String serialNumber, String description,
            PropertyCondition condition, String location, Long orgUnitId, String orgUnitName, LocalDate purchaseDate,
            BigDecimal purchaseValue, PropertyStatus status, HolderSummary holder) {}

    public record AssignmentResponse(
            Long id, Long itemId, String tagNumber, String itemName, PropertyCategory category, String serialNumber,
            Long staffProfileId, String staffName, String staffNumber,
            LocalDate issuedOn, PropertyCondition conditionOut, LocalDate expectedReturnOn, String issueNotes,
            String issuedBy, LocalDate returnedOn, PropertyCondition conditionIn, PropertyStatus returnOutcome,
            String returnNotes, String receivedBy, boolean overdue) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String unitName) {}

    public record UnitOption(Long id, String name) {}

    public record Options(List<StaffOption> staff, List<UnitOption> units) {}
}
