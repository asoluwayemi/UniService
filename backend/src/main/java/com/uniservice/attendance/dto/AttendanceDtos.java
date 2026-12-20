package com.uniservice.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public final class AttendanceDtos {
    private AttendanceDtos() {}

    public record AttendanceResponse(
            Long id, Long staffProfileId, String staffName, String staffNumber, LocalDate workDate,
            Instant clockIn, Instant clockOut, boolean late, boolean manualEntry, String note) {}

    public record ManualEntryRequest(
            @NotNull Long staffProfileId, @NotNull LocalDate workDate, @NotNull Instant clockIn,
            Instant clockOut, @Size(max = 500) String note) {}

    public record StaffAttendanceSummary(
            Long staffProfileId, String staffName, String staffNumber,
            int workingDays, int presentDays, int lateDays, int leaveDays, int absentDays, double hoursWorked) {}

    public record AttendanceReport(String month, int workingDays, java.util.List<StaffAttendanceSummary> staff) {}
}
