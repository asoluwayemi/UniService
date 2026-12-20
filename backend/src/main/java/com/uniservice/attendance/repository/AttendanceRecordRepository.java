package com.uniservice.attendance.repository;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {
    Optional<AttendanceRecord> findByStaffProfileAndWorkDate(StaffProfile staffProfile, LocalDate workDate);
    List<AttendanceRecord> findByStaffProfileAndWorkDateBetweenOrderByWorkDateDesc(StaffProfile staffProfile, LocalDate from, LocalDate to);
    List<AttendanceRecord> findByWorkDateBetween(LocalDate from, LocalDate to);
}
