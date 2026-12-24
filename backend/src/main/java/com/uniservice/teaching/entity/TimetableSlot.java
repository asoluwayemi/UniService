package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** A weekly class meeting of an offering: day, time and venue. */
@Entity
@Table(name = "teaching_timetable_slots")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TimetableSlot extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "offering_id") private CourseOffering offering;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private SlotKind kind;
    @Enumerated(EnumType.STRING) @Column(name = "day_of_week", nullable = false, length = 10) private DayOfWeek dayOfWeek;
    @Column(name = "start_time", nullable = false) private LocalTime startTime;
    @Column(name = "end_time", nullable = false) private LocalTime endTime;
    @Column(nullable = false, length = 100) private String venue;

    public boolean overlaps(TimetableSlot o) {
        return dayOfWeek == o.dayOfWeek && startTime.isBefore(o.endTime) && o.startTime.isBefore(endTime);
    }
}
