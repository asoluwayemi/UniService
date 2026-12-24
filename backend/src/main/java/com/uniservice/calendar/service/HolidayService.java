package com.uniservice.calendar.service;

import com.uniservice.auth.entity.User;
import com.uniservice.calendar.dto.HolidayDtos.*;
import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/** HR's list of public holidays and closures, and the view of it staff get. */
@Service
@RequiredArgsConstructor
public class HolidayService {

    /** How far ahead the dashboard looks for upcoming holidays, and how many it shows. */
    static final int UPCOMING_DAYS = 90;
    static final int UPCOMING_LIMIT = 5;
    static final int MAX_RANGE_DAYS = 400;

    /** Nigeria's public holidays that fall on the same date every year. Easter, Eid and Maulud are added by hand. */
    static final List<Map.Entry<MonthDay, String>> NIGERIA_FIXED = List.of(
            Map.entry(MonthDay.of(1, 1), "New Year's Day"),
            Map.entry(MonthDay.of(5, 1), "Workers' Day"),
            Map.entry(MonthDay.of(6, 12), "Democracy Day"),
            Map.entry(MonthDay.of(10, 1), "Independence Day"),
            Map.entry(MonthDay.of(12, 25), "Christmas Day"),
            Map.entry(MonthDay.of(12, 26), "Boxing Day"));

    private final PublicHolidayRepository holidays;
    private final OrgUnitRepository orgUnits;
    private final StaffProfileRepository staffProfiles;
    private final WorkCalendar calendar;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public List<HolidayItem> forYear(User user, int year) {
        return range(user, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    @Transactional(readOnly = true)
    public List<HolidayItem> range(User user, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) throw new IllegalArgumentException("The end date must not be before the start date");
        if (from.plusDays(MAX_RANGE_DAYS).isBefore(to)) throw new IllegalArgumentException("Choose a range of at most a year");
        return calendar.holidaysFor(from, to, unitOf(user)).stream().map(HolidayService::item).toList();
    }

    @Transactional(readOnly = true)
    public List<HolidayItem> upcoming(User user) {
        LocalDate today = LocalDate.now(clock);
        return calendar.holidaysFor(today, today.plusDays(UPCOMING_DAYS), unitOf(user)).stream()
                .limit(UPCOMING_LIMIT).map(HolidayService::item).toList();
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional(readOnly = true)
    public List<ManagedHoliday> list(int year) {
        return yearOf(year).stream().map(HolidayService::managed).toList();
    }

    @Transactional
    public ManagedHoliday create(HolidayRequest r, User actor) {
        String name = r.name().trim();
        if (holidays.existsByHolidayDateAndNameIgnoreCase(r.date(), name)) {
            throw new IllegalArgumentException(name + " is already listed on " + r.date());
        }
        PublicHoliday h = PublicHoliday.builder().build();
        h.setCreatedBy(actor.getUsername());
        apply(h, r, actor);
        return managed(holidays.save(h));
    }

    @Transactional
    public ManagedHoliday update(Long id, HolidayRequest r, User actor) {
        PublicHoliday h = find(id);
        String name = r.name().trim();
        boolean renamed = !h.getHolidayDate().equals(r.date()) || !h.getName().equalsIgnoreCase(name);
        if (renamed && holidays.existsByHolidayDateAndNameIgnoreCase(r.date(), name)) {
            throw new IllegalArgumentException(name + " is already listed on " + r.date());
        }
        apply(h, r, actor);
        return managed(holidays.save(h));
    }

    @Transactional
    public void delete(Long id) {
        holidays.delete(find(id));
    }

    /**
     * Copies last year's same-date-every-year days (with their units) into {@code year}. Moveable days such as
     * Easter or Eid are not copied: their dates change, so HR adds them when they are announced.
     */
    @Transactional
    public FillResult copyFromPreviousYear(int year, User actor) {
        checkYear(year);
        List<PublicHoliday> last = yearOf(year - 1);
        if (last.isEmpty()) throw new IllegalArgumentException("Nothing is listed for " + (year - 1) + " to copy");
        int added = 0;
        List<String> skipped = new ArrayList<>();
        for (PublicHoliday old : last) {
            if (!old.isFixedDate()) {
                skipped.add(old.getName() + " (date changes each year: add it by hand)");
                continue;
            }
            MonthDay md = MonthDay.from(old.getHolidayDate());
            if (!md.isValidYear(year)) {
                skipped.add(old.getName() + " (29 February)");
                continue;
            }
            LocalDate date = md.atYear(year);
            if (holidays.existsByHolidayDateAndNameIgnoreCase(date, old.getName())) {
                skipped.add(old.getName() + " (already listed)");
                continue;
            }
            PublicHoliday copy = PublicHoliday.builder().holidayDate(date).name(old.getName()).type(old.getType())
                    .fixedDate(true).notes(old.getNotes()).units(new HashSet<>(old.getUnits())).build();
            stamp(copy, actor);
            holidays.save(copy);
            added++;
        }
        return new FillResult(year, added, skipped, list(year));
    }

    /** Adds Nigeria's fixed-date public holidays for {@code year}, leaving any already listed alone. */
    @Transactional
    public FillResult addNigeriaFixed(int year, User actor) {
        checkYear(year);
        int added = 0;
        List<String> skipped = new ArrayList<>();
        for (Map.Entry<MonthDay, String> e : NIGERIA_FIXED) {
            LocalDate date = e.getKey().atYear(year);
            if (holidays.existsByHolidayDateAndNameIgnoreCase(date, e.getValue())) {
                skipped.add(e.getValue() + " (already listed)");
                continue;
            }
            PublicHoliday h = PublicHoliday.builder().holidayDate(date).name(e.getValue())
                    .type(HolidayType.PUBLIC_HOLIDAY).fixedDate(true).build();
            stamp(h, actor);
            holidays.save(h);
            added++;
        }
        return new FillResult(year, added, skipped, list(year));
    }

    public int currentYear() {
        return LocalDate.now(clock).getYear();
    }

    // ---- helpers ----

    private void apply(PublicHoliday h, HolidayRequest r, User actor) {
        h.setHolidayDate(r.date());
        h.setName(r.name().trim());
        h.setType(r.type());
        h.setFixedDate(r.fixedDate());
        h.setNotes(r.notes() == null || r.notes().isBlank() ? null : r.notes().trim());
        Set<OrgUnit> units = new HashSet<>();
        for (Long unitId : r.unitIds() == null ? List.<Long>of() : r.unitIds()) {
            units.add(orgUnits.findById(unitId).orElseThrow(() -> new IllegalArgumentException("Unit not found")));
        }
        h.getUnits().clear();
        h.getUnits().addAll(units);
        stamp(h, actor);
    }

    private void stamp(PublicHoliday h, User actor) {
        if (h.getCreatedBy() == null) h.setCreatedBy(actor.getUsername());
        h.setUpdatedBy(actor.getUsername());
        h.setUpdatedAt(Instant.now(clock));
    }

    private List<PublicHoliday> yearOf(int year) {
        return holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    private static void checkYear(int year) {
        if (year < 2000 || year > 2100) throw new IllegalArgumentException("Choose a year between 2000 and 2100");
    }

    private OrgUnit unitOf(User user) {
        return staffProfiles.findByUser(user).map(StaffProfile::getOrgUnit).orElse(null);
    }

    private PublicHoliday find(Long id) {
        return holidays.findById(id).orElseThrow(() -> new NoSuchElementException("Holiday not found"));
    }

    static String appliesTo(PublicHoliday h) {
        if (h.getUnits().isEmpty()) return "Whole university";
        return h.getUnits().stream().map(OrgUnit::getName).sorted(String.CASE_INSENSITIVE_ORDER)
                .reduce((a, b) -> a + ", " + b).orElse("");
    }

    private static HolidayItem item(PublicHoliday h) {
        return new HolidayItem(h.getId(), h.getHolidayDate(), h.getName(), h.getType(), appliesTo(h));
    }

    private static ManagedHoliday managed(PublicHoliday h) {
        List<UnitOption> units = h.getUnits().stream().map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        return new ManagedHoliday(h.getId(), h.getHolidayDate(), h.getName(), h.getType(), h.isFixedDate(),
                h.getNotes(), units, appliesTo(h));
    }
}
