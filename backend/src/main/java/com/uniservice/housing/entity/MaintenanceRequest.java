package com.uniservice.housing.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A repair the occupant of a unit reports; the housing officer schedules it and marks it done. */
@Entity
@Table(name = "housing_maintenance_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MaintenanceRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "allocation_id") private HousingAllocation allocation;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private MaintenanceCategory category;
    @Column(nullable = false, length = 2000) private String description;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) private MaintenanceUrgency urgency;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "photo_document_id") private StoredDocument photo;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private MaintenanceStatus status = MaintenanceStatus.REPORTED;
    @Column(name = "scheduled_for") private LocalDate scheduledFor;
    @Column(name = "officer_note", length = 1000) private String officerNote;
    @Column(name = "completed_on") private LocalDate completedOn;
}
