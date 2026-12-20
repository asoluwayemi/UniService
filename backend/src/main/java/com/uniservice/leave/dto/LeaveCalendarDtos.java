package com.uniservice.leave.dto;

import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;

import java.time.LocalDate;
import java.util.List;

/** Read models for the leave calendar and for the clash check shown while reviewing a request. */
public final class LeaveCalendarDtos {
    private LeaveCalendarDtos() {}

    /** Whose calendar this is: the caller's own unit, the units they head, or the whole university (HR). */
    public enum Scope { MY_UNIT, TEAM, UNIVERSITY }

    public record Query(LocalDate from, LocalDate to, Long unitId, LeaveType leaveType,
                        boolean includePending, int clashPercent) {}

    public record UnitOption(Long id, String name) {}

    /** One block of leave. leaveType is left out of the staff view, and reasons are never sent. */
    public record Entry(Long leaveRequestId, Long staffProfileId, String staffName, Long unitId, String unitName,
                        LeaveType leaveType, LocalDate startDate, LocalDate endDate, LeaveStatus status) {}

    public record ClashUnit(Long unitId, String unitName, int away, int headcount) {}

    public record Day(LocalDate date, int awayCount, int pendingCount, boolean clash, List<ClashUnit> clashUnits) {}

    public record CalendarView(Scope scope, LocalDate from, LocalDate to, Long unitId, String unitName,
                               int staffCount, int clashPercent, boolean includePending,
                               List<UnitOption> units, List<Entry> entries, List<Day> days) {}

    public record Overlap(Long leaveRequestId, String staffName, LeaveType leaveType,
                          LocalDate startDate, LocalDate endDate, LeaveStatus status) {}

    /** Who else in the requester's unit is away (or asking to be) during the requested dates. */
    public record OverlapCheck(Long leaveRequestId, String unitName, int unitHeadcount, int peakAway,
                               List<Overlap> overlaps) {}
}
