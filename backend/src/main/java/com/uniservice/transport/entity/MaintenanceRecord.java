package com.uniservice.transport.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Work done on a vehicle. A routine service ({@code service}) restarts the service reminder. */
@Entity
@Table(name = "transport_maintenance")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MaintenanceRecord extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "vehicle_id") private Vehicle vehicle;
    @Column(name = "done_on", nullable = false) private LocalDate doneOn;
    @Column(name = "work_done", nullable = false, length = 1000) private String workDone;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal cost;
    @Column(name = "odometer_km") private Integer odometerKm;
    @Column(name = "is_service", nullable = false) private boolean service;
    @Column(name = "recorded_by", nullable = false) private String recordedBy;
}
