package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A semester of a session, e.g. First Semester. Only one semester is current at a time. */
@Entity
@Table(name = "teaching_semesters")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Semester extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "session_id") private AcademicSession session;
    @Column(nullable = false, length = 50) private String name;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "is_current", nullable = false) private boolean current;

    public String label() { return session.getName() + " " + name; }
}
