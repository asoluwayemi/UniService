package com.uniservice.calendar.service;

import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.org.entity.OrgUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/**
 * The university's working days: Monday to Friday, less the public holidays and closures HR lists. A listed day
 * with units only applies to staff in those units or below them. Used by leave, overtime and attendance.
 */
@Component
@RequiredArgsConstructor
public class WorkCalendar {

    private final PublicHolidayRepository holidays;

    public static boolean isWeekend(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY;
    }

    /** Whether a listed day applies to someone in {@code unit} (null: someone in no unit, so only university-wide days). */
    public static boolean appliesTo(PublicHoliday h, OrgUnit unit) {
        if (h.getUnits().isEmpty()) return true;
        Set<Long> targets = new HashSet<>();
        for (OrgUnit u : h.getUnits()) targets.add(u.getId());
        Set<Long> seen = new HashSet<>();
        for (OrgUnit u = unit; u != null && seen.add(u.getId()); u = u.getParent()) {
            if (targets.contains(u.getId())) return true;
        }
        return false;
    }

    /** Every listed day between the two dates (inclusive), whoever it applies to. */
    @Transactional(readOnly = true)
    public List<PublicHoliday> listed(LocalDate from, LocalDate to) {
        return holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(from, to);
    }

    /** The listed days between the two dates (inclusive) that apply to someone in {@code unit}. */
    @Transactional(readOnly = true)
    public List<PublicHoliday> holidaysFor(LocalDate from, LocalDate to, OrgUnit unit) {
        return holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(from, to).stream()
                .filter(h -> appliesTo(h, unit)).toList();
    }

    /** Dates between the two (inclusive) that are listed non-working days for someone in {@code unit}. */
    @Transactional(readOnly = true)
    public Set<LocalDate> nonWorkingDates(LocalDate from, LocalDate to, OrgUnit unit) {
        Set<LocalDate> dates = new HashSet<>();
        for (PublicHoliday h : holidaysFor(from, to, unit)) dates.add(h.getHolidayDate());
        return dates;
    }

    /** Working days from {@code from} to {@code to} inclusive: weekdays that are not listed days for the unit. */
    @Transactional(readOnly = true)
    public int workingDays(LocalDate from, LocalDate to, OrgUnit unit) {
        if (to.isBefore(from)) return 0;
        Set<LocalDate> off = nonWorkingDates(from, to, unit);
        int count = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (!isWeekend(d) && !off.contains(d)) count++;
        }
        return count;
    }

    /** The listed public holiday (not a closure) on that day for someone in {@code unit}, if there is one. */
    @Transactional(readOnly = true)
    public Optional<PublicHoliday> publicHolidayOn(LocalDate day, OrgUnit unit) {
        return holidaysFor(day, day, unit).stream().filter(h -> h.getType() == HolidayType.PUBLIC_HOLIDAY).findFirst();
    }
}
