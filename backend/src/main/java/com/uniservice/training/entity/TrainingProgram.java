package com.uniservice.training.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "training_programs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TrainingProgram extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Enumerated(EnumType.STRING) @Column(name = "training_type", nullable = false, length = 30) private TrainingType trainingType;
    @Column(length = 200) private String provider;
    @Column(length = 2000) private String description;
    @Column(length = 200) private String location;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "duration_hours", nullable = false) private Integer durationHours;
    /** Null means unlimited. */
    private Integer capacity;
    @Column(name = "cost_per_participant", precision = 14, scale = 2) private BigDecimal costPerParticipant;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private ProgramStatus status = ProgramStatus.OPEN;
}
