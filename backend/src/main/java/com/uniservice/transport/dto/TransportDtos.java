package com.uniservice.transport.dto;

import com.uniservice.transport.entity.TransportStatus;
import com.uniservice.transport.entity.VehicleStatus;
import com.uniservice.transport.entity.VehicleType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class TransportDtos {
    private TransportDtos() {}

    // ---- fleet ----

    public record VehicleInput(@NotBlank @Size(max = 20) String plateNumber,
                               @NotBlank @Size(max = 60) String make,
                               @NotBlank @Size(max = 60) String model,
                               @NotNull VehicleType type,
                               @Min(1) @Max(100) int seats,
                               @NotNull VehicleStatus status,
                               Long propertyItemId,
                               LocalDate insuranceExpiry,
                               LocalDate roadworthinessExpiry,
                               @Min(0) int odometerKm,
                               @Min(1) Integer serviceIntervalKm,
                               @Min(1) @Max(60) Integer serviceIntervalMonths,
                               LocalDate lastServiceDate,
                               @Min(0) Integer lastServiceOdometerKm,
                               @Size(max = 1000) String notes) {}

    /** A reminder about the fleet: a document running out, a service due or a driver's licence expiring. */
    public record Alert(String kind, String subject, String message, LocalDate dueDate, boolean overdue) {}

    public record VehicleResponse(Long id, String plateNumber, String make, String model, VehicleType type, int seats,
                                  VehicleStatus status, Long propertyItemId, String propertyTagNumber,
                                  LocalDate insuranceExpiry, LocalDate roadworthinessExpiry, int odometerKm,
                                  Integer serviceIntervalKm, Integer serviceIntervalMonths, LocalDate lastServiceDate,
                                  Integer lastServiceOdometerKm, Integer nextServiceKm, LocalDate nextServiceDate,
                                  String notes, List<Alert> alerts) {}

    public record DriverInput(@NotNull Long staffProfileId, @NotBlank @Size(max = 40) String licenceNumber,
                              @NotNull LocalDate licenceExpiry, boolean active) {}

    public record DriverResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                 String licenceNumber, LocalDate licenceExpiry, boolean active, List<Alert> alerts) {}

    public record MaintenanceInput(@NotNull LocalDate doneOn, @NotBlank @Size(max = 1000) String workDone,
                                   @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal cost,
                                   @Min(0) Integer odometerKm, boolean service) {}

    public record MaintenanceResponse(Long id, Long vehicleId, LocalDate doneOn, String workDone, BigDecimal cost,
                                      Integer odometerKm, boolean service, String recordedBy) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String unitName) {}

    public record PropertyOption(Long id, String tagNumber, String name) {}

    public record FleetOptions(List<StaffOption> staff, List<PropertyOption> property) {}

    // ---- requests ----

    public record RequestInput(@NotBlank @Size(max = 500) String purpose,
                               @NotBlank @Size(max = 200) String pickup,
                               @NotBlank @Size(max = 200) String destination,
                               @NotNull LocalDateTime departAt,
                               @NotNull LocalDateTime returnAt,
                               @Min(1) @Max(100) int passengers,
                               Long travelRequestId) {}

    /** Approve, or reject with {@code comment} as the reason. */
    public record Decision(boolean approve, @Size(max = 1000) String comment) {}

    public record AssignInput(@NotNull Long vehicleId, @NotNull Long driverId, @Size(max = 1000) String comment) {}

    public record ReasonInput(@NotBlank @Size(max = 1000) String reason) {}

    public record StartTripInput(@NotNull @Min(0) Integer odometerOut, @NotNull LocalDateTime actualDepartAt) {}

    public record FinishTripInput(@NotNull @Min(0) Integer odometerIn, @NotNull LocalDateTime actualReturnAt,
                                  @Size(max = 1000) String notes) {}

    public record FileInfo(String fileName, long sizeBytes) {}

    public record FuelResponse(Long id, LocalDate boughtOn, BigDecimal litres, BigDecimal amount, FileInfo receipt,
                               String recordedBy) {}

    public record TransportResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                    Long travelRequestId, String travelDestination, String purpose, String pickup,
                                    String destination, LocalDateTime departAt, LocalDateTime returnAt, int passengers,
                                    TransportStatus status, String headApproverName, String headDecidedBy,
                                    Instant headDecidedAt, String headComment, String officerDecidedBy,
                                    Instant officerDecidedAt, String officerComment, Long vehicleId, String vehiclePlate,
                                    String vehicleLabel, Long driverId, String driverName, Instant withdrawnAt,
                                    Integer odometerOut, Integer odometerIn, Integer distanceKm,
                                    LocalDateTime actualDepartAt, LocalDateTime actualReturnAt, String tripNotes,
                                    String loggedBy, List<FuelResponse> fuel, BigDecimal fuelLitres,
                                    BigDecimal fuelAmount, Instant createdAt) {}

    /** An approved duty-travel request of the signed-in staff member that transport can be booked for. */
    public record TravelOption(Long id, String destination, LocalDate departureDate, LocalDate returnDate) {}

    /** What the transport pages need to know about the signed-in person. */
    public record Me(boolean driver, long toReview, List<TravelOption> travel) {}

    public record VehicleOption(Long id, String plateNumber, String label, VehicleType type, int seats, VehicleStatus status) {}

    public record DriverOption(Long id, String name, LocalDate licenceExpiry) {}

    /** Vehicles with enough seats and drivers free for the whole trip, smallest suitable vehicle first. */
    public record Suggestions(List<VehicleOption> vehicles, List<DriverOption> drivers) {}

    // ---- board and reports ----

    public record Booking(Long requestId, LocalDateTime departAt, LocalDateTime returnAt, TransportStatus status,
                          String destination, String staffName, String driverName) {}

    public record BoardRow(VehicleOption vehicle, List<Booking> bookings) {}

    public record Board(LocalDate weekStart, LocalDate weekEnd, List<BoardRow> rows, long waiting) {}

    public record UnitMonth(String unitName, String month, long trips) {}

    public record VehicleUsage(Long vehicleId, String plateNumber, String label, long trips, long distanceKm,
                               BigDecimal litres, BigDecimal fuelCost, BigDecimal kmPerLitre, BigDecimal costPerKm,
                               BigDecimal maintenanceCost) {}

    public record Report(LocalDate from, LocalDate to, List<UnitMonth> units, List<VehicleUsage> vehicles,
                         List<VehicleOption> idle) {}
}
