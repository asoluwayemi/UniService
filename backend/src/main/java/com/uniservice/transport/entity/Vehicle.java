package com.uniservice.transport.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.property.entity.PropertyItem;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A university vehicle in the fleet, optionally the same vehicle as an item on the property register. */
@Entity
@Table(name = "transport_vehicles")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Vehicle extends BaseEntity {
    @Column(name = "plate_number", nullable = false, unique = true, length = 20) private String plateNumber;
    @Column(nullable = false, length = 60) private String make;
    @Column(nullable = false, length = 60) private String model;
    @Enumerated(EnumType.STRING) @Column(name = "vehicle_type", nullable = false, length = 20) private VehicleType type;
    /** Passenger seats, not counting the driver. */
    @Column(nullable = false) private int seats;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private VehicleStatus status = VehicleStatus.AVAILABLE;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "property_item_id") private PropertyItem propertyItem;
    @Column(name = "insurance_expiry") private LocalDate insuranceExpiry;
    @Column(name = "roadworthiness_expiry") private LocalDate roadworthinessExpiry;
    /** The latest odometer reading known, from trip logs and maintenance. */
    @Column(name = "odometer_km", nullable = false) private int odometerKm;
    @Column(name = "service_interval_km") private Integer serviceIntervalKm;
    @Column(name = "service_interval_months") private Integer serviceIntervalMonths;
    @Column(name = "last_service_date") private LocalDate lastServiceDate;
    @Column(name = "last_service_odometer_km") private Integer lastServiceOdometerKm;
    @Column(length = 1000) private String notes;
}
