package com.uniservice.calendar.dto;

import com.uniservice.calendar.entity.HolidayType;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public final class HolidayDtos {
    private HolidayDtos() {}

    public record UnitOption(Long id, String name) {}

    /** What staff see: no notes, and only the days that apply to them. */
    public record HolidayItem(Long id, LocalDate date, String name, HolidayType type, String appliesTo) {}

    public record ManagedHoliday(Long id, LocalDate date, String name, HolidayType type, boolean fixedDate,
                                 String notes, List<UnitOption> units, String appliesTo) {}

    public record HolidayRequest(@NotNull LocalDate date, @NotBlank @Size(max = 150) String name,
                                 @NotNull HolidayType type, boolean fixedDate, @Size(max = 500) String notes,
                                 List<Long> unitIds) {}

    /** Result of a one-click fill: how many days were added and which were skipped because they were already listed. */
    public record FillResult(int year, int added, List<String> skipped, List<ManagedHoliday> holidays) {}
}
