package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** An academic session such as 2026/2027. */
@Entity
@Table(name = "teaching_sessions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AcademicSession extends BaseEntity {
    @Column(nullable = false, length = 20, unique = true) private String name;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
}
