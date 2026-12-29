package com.uniservice.roster.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** A kind of shift a unit runs, e.g. "Night 22:00–06:00", which crosses midnight and so ends the next day. */
@Entity
@Table(name = "roster_shift_types")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ShiftType extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(nullable = false, length = 60) private String name;
    @Column(nullable = false, length = 10) private String code;
    @Column(name = "start_time", nullable = false) private LocalTime startTime;
    @Column(name = "end_time", nullable = false) private LocalTime endTime;
    @Column(name = "crosses_midnight", nullable = false) private boolean crossesMidnight;
    @Column(nullable = false) @Builder.Default private boolean active = true;

    public LocalDateTime startOn(LocalDate day) { return day.atTime(startTime); }

    public LocalDateTime endOn(LocalDate day) { return (crossesMidnight ? day.plusDays(1) : day).atTime(endTime); }
}
