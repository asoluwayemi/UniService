package com.uniservice.roster.dto;

import com.uniservice.roster.entity.RosterStatus;
import com.uniservice.roster.entity.SwapStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class RosterDtos {
    private RosterDtos() {}

    public record UnitOption(Long id, String name) {}

    public record StaffOption(Long id, String name, String staffNumber, String designation, String unitName) {}

    // ---- shift types ----

    public record ShiftTypeInput(@NotNull Long unitId, @NotBlank @Size(max = 60) String name, @NotBlank @Size(max = 10) String code,
                                 @NotNull LocalTime startTime, @NotNull LocalTime endTime, boolean crossesMidnight,
                                 Boolean active) {}

    public record ShiftTypeView(Long id, Long unitId, String unitName, String name, String code, LocalTime startTime,
                                LocalTime endTime, boolean crossesMidnight, boolean active, double hours) {}

    // ---- rosters ----

    public record RosterInput(@NotNull Long unitId, @NotBlank @Size(max = 150) String title, @NotNull LocalDate periodStart,
                              @NotNull LocalDate periodEnd, @Size(max = 1000) String notes) {}

    public record RosterSummary(Long id, Long unitId, String unitName, String title, LocalDate periodStart, LocalDate periodEnd,
                                RosterStatus status, String notes, long shifts, Instant publishedAt, String publishedBy) {}

    /** {@code warnings} are clashes for the person on the shift: approved leave, an overlapping shift, too little rest. */
    public record ShiftView(Long id, Long rosterId, String rosterTitle, String unitName, Long shiftTypeId, String shiftName,
                            String shiftCode, Long staffProfileId, String staffName, String staffNumber, LocalDate shiftDate,
                            LocalDateTime startsAt, LocalDateTime endsAt, String note, List<String> warnings) {}

    public record RosterDetail(RosterSummary roster, List<ShiftTypeView> shiftTypes, List<StaffOption> staff,
                               List<ShiftView> shifts, int minRestHours) {}

    public record ShiftEntry(@NotNull Long staffProfileId, @NotNull Long shiftTypeId, @NotNull LocalDate date,
                             @Size(max = 500) String note) {}

    public record AssignRequest(@NotEmpty @Size(max = 500) List<@Valid ShiftEntry> entries) {}

    /** {@code skipped} says why each entry that was not added was left out. */
    public record AssignResult(List<ShiftView> added, List<String> skipped) {}

    // ---- attendance: expected vs actual ----

    /**
     * How a rostered shift compares with the attendance record of its day. {@code status} is UPCOMING, IN_PROGRESS,
     * ON_TIME, LATE, ABSENT or ON_LEAVE. {@code extraMinutes} is time worked after the rostered end, which can be
     * claimed as overtime.
     */
    public record ShiftAttendance(Long shiftId, Long staffProfileId, String staffName, String staffNumber, String shiftName,
                                  LocalDate shiftDate, LocalDateTime startsAt, LocalDateTime endsAt, String status,
                                  LocalDateTime clockIn, LocalDateTime clockOut, int lateMinutes, int earlyLeaveMinutes,
                                  int extraMinutes) {}

    // ---- self service and swaps ----

    public record MyShifts(boolean hasProfile, Long staffProfileId, List<ShiftView> upcoming, List<ShiftAttendance> recent, List<SwapView> swaps) {}

    /** A colleague the shift could go to, their own upcoming shifts on the roster, and clashes if they took it. */
    public record ColleagueOption(Long staffProfileId, String name, String staffNumber, List<ShiftView> shifts,
                                  List<String> warnings) {}

    public record SwapInput(@NotNull Long colleagueStaffProfileId, Long colleagueShiftId, @NotBlank @Size(max = 500) String reason) {}

    public record SwapAnswer(boolean accept, @Size(max = 500) String comment) {}

    public record SwapDecision(boolean approve, @Size(max = 500) String comment) {}

    /** {@code warnings} are the clashes the swap would cause, shown while it is open. */
    public record SwapView(Long id, SwapStatus status, ShiftView shift, ShiftView colleagueShift, Long requesterId,
                           String requesterName, Long colleagueId, String colleagueName, String reason,
                           String colleagueComment, Instant colleagueRespondedAt, String supervisorName, String decidedBy,
                           String decisionComment, Instant decidedAt, Instant createdAt, List<String> warnings) {}
}
