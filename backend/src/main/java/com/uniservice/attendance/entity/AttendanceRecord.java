package com.uniservice.attendance.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "attendance_records")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AttendanceRecord extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @Column(name = "work_date", nullable = false) private LocalDate workDate;
    @Column(name = "clock_in", nullable = false) private Instant clockIn;
    @Column(name = "clock_out") private Instant clockOut;
    @Column(nullable = false) private boolean late;
    @Column(name = "manual_entry", nullable = false) private boolean manualEntry;
    @Column(length = 500) private String note;
}
