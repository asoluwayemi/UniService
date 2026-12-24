package com.uniservice.calendar;

import com.uniservice.auth.entity.User;
import com.uniservice.calendar.dto.HolidayDtos.*;
import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.calendar.service.HolidayService;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HolidayServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Mock private PublicHolidayRepository repo;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private StaffProfileRepository staffProfiles;

    private final List<PublicHoliday> store = new ArrayList<>();
    private HolidayService service;
    private WorkCalendar calendar;
    private User hr, staff;
    private OrgUnit faculty, physics, library;

    @BeforeEach
    void setUp() {
        calendar = new WorkCalendar(repo);
        service = new HolidayService(repo, orgUnits, staffProfiles, calendar,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        hr = User.builder().username("hr@uni.edu").firstName("Hauwa").lastName("Bello").build();
        hr.setId(1L);
        staff = User.builder().username("ada@uni.edu").firstName("Ada").lastName("Obi").build();
        staff.setId(2L);
        faculty = unit(10L, "Faculty of Science", null);
        physics = unit(11L, "Physics", faculty);
        library = unit(12L, "Library", null);

        // The repository is backed by a list.
        lenient().when(repo.save(any())).thenAnswer(inv -> {
            PublicHoliday h = inv.getArgument(0);
            if (h.getId() == null) {
                h.setId(100L + store.size());
                store.add(h);
            }
            return h;
        });
        lenient().when(repo.findByHolidayDateBetweenOrderByHolidayDateAsc(any(), any())).thenAnswer(inv -> store.stream()
                .filter(h -> !h.getHolidayDate().isBefore(inv.getArgument(0)) && !h.getHolidayDate().isAfter(inv.getArgument(1)))
                .sorted(Comparator.comparing(PublicHoliday::getHolidayDate)).toList());
        lenient().when(repo.existsByHolidayDateAndNameIgnoreCase(any(), any())).thenAnswer(inv -> store.stream()
                .anyMatch(h -> h.getHolidayDate().equals(inv.getArgument(0)) && h.getName().equalsIgnoreCase(inv.getArgument(1))));
        lenient().when(orgUnits.findById(any())).thenAnswer(inv -> Optional.ofNullable(
                Map.of(10L, faculty, 11L, physics, 12L, library).get(inv.<Long>getArgument(0))));
    }

    private static OrgUnit unit(long id, String name, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).parent(parent).build();
        u.setId(id);
        return u;
    }

    private PublicHoliday listed(LocalDate date, String name, HolidayType type, boolean fixed, OrgUnit... units) {
        PublicHoliday h = PublicHoliday.builder().holidayDate(date).name(name).type(type).fixedDate(fixed)
                .units(new HashSet<>(List.of(units))).build();
        return repo.save(h);
    }

    @Test
    void addsNigeriasFixedHolidaysOnce() {
        FillResult first = service.addNigeriaFixed(2027, hr);

        assertThat(first.added()).isEqualTo(6);
        assertThat(first.holidays()).extracting(ManagedHoliday::date).containsExactly(
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 5, 1), LocalDate.of(2027, 6, 12),
                LocalDate.of(2027, 10, 1), LocalDate.of(2027, 12, 25), LocalDate.of(2027, 12, 26));
        assertThat(first.holidays()).allMatch(h -> h.type() == HolidayType.PUBLIC_HOLIDAY && h.fixedDate());

        FillResult again = service.addNigeriaFixed(2027, hr);
        assertThat(again.added()).isZero();
        assertThat(again.skipped()).hasSize(6);
        assertThat(store).hasSize(6);
    }

    @Test
    void copiesLastYearsFixedDaysButNotMoveableOnes() {
        listed(LocalDate.of(2026, 10, 1), "Independence Day", HolidayType.PUBLIC_HOLIDAY, true);
        listed(LocalDate.of(2026, 4, 3), "Good Friday", HolidayType.PUBLIC_HOLIDAY, false);
        listed(LocalDate.of(2026, 11, 20), "Library stocktaking", HolidayType.UNIVERSITY_CLOSURE, true, library);

        FillResult result = service.copyFromPreviousYear(2027, hr);

        assertThat(result.added()).isEqualTo(2);
        assertThat(result.skipped()).singleElement().asString().contains("Good Friday");
        ManagedHoliday stocktaking = result.holidays().stream().filter(h -> h.name().equals("Library stocktaking")).findFirst().orElseThrow();
        assertThat(stocktaking.date()).isEqualTo(LocalDate.of(2027, 11, 20));
        assertThat(stocktaking.units()).extracting(UnitOption::name).containsExactly("Library");
        assertThat(stocktaking.appliesTo()).isEqualTo("Library");
    }

    @Test
    void copyingAnEmptyYearSaysSo() {
        assertThatThrownBy(() -> service.copyFromPreviousYear(2027, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Nothing is listed for 2026");
    }

    @Test
    void createRejectsADuplicateAndAnUnknownUnit() {
        HolidayRequest eid = new HolidayRequest(LocalDate.of(2027, 3, 20), "Eid-el-Fitr", HolidayType.PUBLIC_HOLIDAY, false, null, List.of());
        ManagedHoliday created = service.create(eid, hr);
        assertThat(created.appliesTo()).isEqualTo("Whole university");

        assertThatThrownBy(() -> service.create(eid, hr)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already listed");
        assertThatThrownBy(() -> service.create(new HolidayRequest(LocalDate.of(2027, 3, 21), "Local", HolidayType.OTHER, false, null,
                List.of(99L)), hr)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unit not found");
    }

    @Test
    void staffOnlySeeDaysThatApplyToTheirUnit() {
        StaffProfile ada = StaffProfile.builder().user(staff).orgUnit(physics).build();
        when(staffProfiles.findByUser(staff)).thenReturn(Optional.of(ada));
        listed(LocalDate.of(2026, 12, 25), "Christmas Day", HolidayType.PUBLIC_HOLIDAY, true);
        listed(LocalDate.of(2026, 12, 18), "Faculty retreat", HolidayType.UNIVERSITY_CLOSURE, false, faculty);
        listed(LocalDate.of(2026, 12, 17), "Library stocktaking", HolidayType.UNIVERSITY_CLOSURE, false, library);
        listed(LocalDate.of(2026, 12, 1), "Already past", HolidayType.OTHER, false);

        assertThat(service.forYear(staff, 2026)).extracting(HolidayItem::name)
                .containsExactly("Already past", "Faculty retreat", "Christmas Day");
        assertThat(service.upcoming(staff)).extracting(HolidayItem::name).containsExactly("Faculty retreat", "Christmas Day");
    }

    @Test
    void workingDaysSkipWeekendsAndListedDays() {
        // Mon 2026-12-21 .. Sun 2027-01-03: 10 weekdays, less Christmas (Fri), Boxing Day (Sat: no effect) and New Year (Fri).
        service.addNigeriaFixed(2026, hr);
        service.addNigeriaFixed(2027, hr);

        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 3), null)).isEqualTo(8);
        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 27), null)).isZero();
        assertThat(calendar.workingDays(LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 27), null)).isZero();
    }

    @Test
    void publicHolidayOnIgnoresClosures() {
        listed(LocalDate.of(2026, 12, 30), "End-of-year closure", HolidayType.UNIVERSITY_CLOSURE, false);
        assertThat(calendar.publicHolidayOn(LocalDate.of(2026, 12, 30), physics)).isEmpty();
        listed(LocalDate.of(2026, 12, 30), "Special holiday", HolidayType.PUBLIC_HOLIDAY, false);
        assertThat(calendar.publicHolidayOn(LocalDate.of(2026, 12, 30), physics)).isPresent();
    }
}
