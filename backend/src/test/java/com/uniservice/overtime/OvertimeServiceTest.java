package com.uniservice.overtime;

import com.uniservice.auth.entity.Permission;
import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.overtime.dto.OvertimeDtos.*;
import com.uniservice.overtime.entity.*;
import com.uniservice.overtime.repository.OvertimeClaimRepository;
import com.uniservice.overtime.repository.OvertimeSettingsRepository;
import com.uniservice.overtime.service.OvertimePayslipContributor;
import com.uniservice.overtime.service.OvertimeService;
import com.uniservice.payroll.dto.PayrollDtos.GenerateRunRequest;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.*;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.payroll.service.PayrollService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OvertimeServiceTest {

    /** A Sunday. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 16);
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 19);
    /** 2,112,000 a year is 176,000 a month; at 176 standard hours that is 1,000 an hour. */
    private static final BigDecimal ANNUAL_BASIC = new BigDecimal("2112000.00");

    @Mock private OvertimeClaimRepository claimRepo;
    @Mock private OvertimeSettingsRepository settingsRepo;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private SalaryScaleRepository scales;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private PayComponentRepository components;
    @Mock private NotificationService notifications;
    @Mock private ApplicationEventPublisher events;
    @Mock private PublicHolidayRepository holidays;

    private OvertimeService service;
    private final List<OvertimeClaim> store = new ArrayList<>();
    private OvertimeSettings settings;
    private User tundeUser, head, deputy, payroll, outsider;
    private StaffProfile tunde;
    private OrgUnit works, estates;

    @BeforeEach
    void setUp() {
        service = new OvertimeService(claimRepo, settingsRepo, staffProfiles, scales, runs, payslips, notifications,
                Clock.fixed(TODAY.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC), new WorkCalendar(holidays));
        settings = OvertimeSettings.builder().weekdayMultiplier(new BigDecimal("1.50")).weekendMultiplier(new BigDecimal("2.00"))
                .holidayMultiplier(new BigDecimal("2.50")).monthlyCapHours(new BigDecimal("40.00"))
                .standardMonthlyHours(new BigDecimal("176.00")).build();
        settings.setId(1L);
        lenient().when(settingsRepo.findFirstByOrderByIdAsc()).thenAnswer(inv -> Optional.of(settings));

        tundeUser = user(5L, "Tunde", "Bakare");
        head = user(6L, "Ngozi", "Eze");
        deputy = user(7L, "Musa", "Ali");
        payroll = user(8L, "Femi", "Ade");
        Permission manage = new Permission();
        manage.setName("PAYROLL_MANAGE");
        Role finance = new Role();
        finance.setPermissions(Set.of(manage));
        payroll.setRoles(Set.of(finance));
        outsider = user(9L, "Bola", "Ojo");

        estates = OrgUnit.builder().name("Estates").head(head).build();
        estates.setId(2L);
        works = OrgUnit.builder().name("Works").parent(estates).build();
        works.setId(3L);
        tunde = StaffProfile.builder().user(tundeUser).staffNumber("UI/NA/77").category(StaffCategory.NON_ACADEMIC)
                .employmentStatus(EmploymentStatus.ACTIVE).gradeLevel(7).gradeStep(2).orgUnit(works).build();
        tunde.setId(10L);
        lenient().when(staffProfiles.findByUser(tundeUser)).thenReturn(Optional.of(tunde));
        lenient().when(scales.findByGradeLevelAndGradeStep(7, 2))
                .thenReturn(Optional.of(SalaryScale.builder().gradeLevel(7).gradeStep(2).annualBasic(ANNUAL_BASIC).build()));

        // The claim repository is backed by a list, so status changes are seen by later queries.
        lenient().when(claimRepo.save(any())).thenAnswer(inv -> {
            OvertimeClaim c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(100L + store.size());
                store.add(c);
            }
            return c;
        });
        lenient().when(claimRepo.findById(anyLong())).thenAnswer(inv -> store.stream()
                .filter(c -> c.getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(claimRepo.findByStaffProfileAndWorkDateBetween(any(), any(), any())).thenAnswer(inv -> store.stream()
                .filter(c -> c.getStaffProfile() == inv.getArgument(0)
                        && !c.getWorkDate().isBefore(inv.getArgument(1)) && !c.getWorkDate().isAfter(inv.getArgument(2))).toList());
        lenient().when(claimRepo.findByStaffProfileAndStatusAndWorkDateLessThanEqualOrderByWorkDateAscIdAsc(any(), any(), any()))
                .thenAnswer(inv -> store.stream().filter(c -> c.getStaffProfile() == inv.getArgument(0)
                        && c.getStatus() == inv.getArgument(1) && !c.getWorkDate().isAfter(inv.getArgument(2))).toList());
        lenient().when(claimRepo.findByStatusOrderByWorkDateAscIdAsc(any())).thenAnswer(inv -> store.stream()
                .filter(c -> c.getStatus() == inv.getArgument(0)).toList());
    }

    private static User user(long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase() + "@uni.edu").firstName(first).lastName(last).build();
        u.setId(id);
        u.setRoles(new HashSet<>());
        return u;
    }

    private static ClaimRequest hours(LocalDate day, String hours) {
        return new ClaimRequest(day, null, null, new BigDecimal(hours), false, "Generator repairs");
    }

    private OvertimeClaim claim(LocalDate day, String hours, OvertimeStatus status) {
        OvertimeClaim c = OvertimeClaim.builder().staffProfile(tunde).workDate(day).hours(new BigDecimal(hours))
                .dayType(OvertimeDayType.WEEKDAY).reason("Work").status(status).build();
        return claimRepo.save(c);
    }

    // ---- rate calculation ----

    @Test
    void amountIsHoursTimesHourlyBasicTimesTheMultiplierForTheDay() {
        BigDecimal monthly = new BigDecimal("176000.00");
        assertThat(OvertimeService.hourlyBasic(monthly, settings)).isEqualByComparingTo("1000.00");
        assertThat(OvertimeService.amount(monthly, new BigDecimal("3"), OvertimeDayType.WEEKDAY, settings)).isEqualByComparingTo("4500.00");
        assertThat(OvertimeService.amount(monthly, new BigDecimal("2.5"), OvertimeDayType.WEEKEND, settings)).isEqualByComparingTo("5000.00");
        assertThat(OvertimeService.amount(monthly, new BigDecimal("4"), OvertimeDayType.PUBLIC_HOLIDAY, settings)).isEqualByComparingTo("10000.00");
        // Rounded once, to the kobo: 100,000 / 176 × 1.5 × 1 = 852.2727…
        assertThat(OvertimeService.amount(new BigDecimal("100000.00"), BigDecimal.ONE, OvertimeDayType.WEEKDAY, settings))
                .isEqualByComparingTo("852.27");
    }

    @Test
    void monthlyBasicIsWorkedOutAsPayrollDoes() {
        assertThat(service.monthlyBasic(tunde)).contains(new BigDecimal("176000.00"));
        tunde.setGradeStep(null);
        assertThat(service.monthlyBasic(tunde)).isEmpty();
    }

    @Test
    void myOvertimeShowsTheHourlyBasicAndAnEstimateForOpenClaims() {
        claim(WEDNESDAY, "2", OvertimeStatus.APPROVED);
        when(claimRepo.findByStaffProfileOrderByWorkDateDescIdDesc(tunde)).thenReturn(store);

        MyOvertime mine = service.mine(tundeUser);

        assertThat(mine.eligible()).isTrue();
        assertThat(mine.hourlyBasic()).isEqualByComparingTo("1000.00");
        assertThat(mine.hoursThisMonth()).isEqualByComparingTo("2");
        assertThat(mine.claims().get(0).estimatedAmount()).isEqualByComparingTo("3000.00");
    }

    // ---- claiming ----

    @Test
    void hoursComeFromTheTimesAndASaturdayIsWeekendWork() {
        ClaimResponse r = service.create(new ClaimRequest(SATURDAY, LocalTime.of(9, 0), LocalTime.of(12, 30), null, false, "Stock count"), tundeUser);

        assertThat(r.hours()).isEqualByComparingTo("3.5");
        assertThat(r.dayType()).isEqualTo(OvertimeDayType.WEEKEND);
        assertThat(r.status()).isEqualTo(OvertimeStatus.PENDING);
        assertThat(r.multiplier()).isEqualByComparingTo("2.00");
        assertThat(r.estimatedAmount()).isEqualByComparingTo("7000.00");
        // The head of the nearest unit above Works is told.
        verify(notifications).notify(eq(head), contains("Tunde Bakare"), eq("/overtime/approvals"));
    }

    @Test
    void anOvernightShiftRunsPastMidnightAndAPublicHolidayIsFlagged() {
        ClaimResponse r = service.create(new ClaimRequest(WEDNESDAY, LocalTime.of(22, 0), LocalTime.of(2, 0), null, true, "Night guard"), tundeUser);
        assertThat(r.hours()).isEqualByComparingTo("4");
        assertThat(r.dayType()).isEqualTo(OvertimeDayType.PUBLIC_HOLIDAY);
    }

    @Test
    void aListedPublicHolidayGetsTheHolidayRateWithoutTheTick() {
        PublicHoliday holiday = PublicHoliday.builder().holidayDate(WEDNESDAY).name("Eid-el-Kabir")
                .type(HolidayType.PUBLIC_HOLIDAY).build();
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(WEDNESDAY, WEDNESDAY)).thenReturn(List.of(holiday));

        ClaimResponse r = service.create(hours(WEDNESDAY, "4"), tundeUser);

        assertThat(r.dayType()).isEqualTo(OvertimeDayType.PUBLIC_HOLIDAY);
        assertThat(r.multiplier()).isEqualByComparingTo("2.50");
    }

    @Test
    void aClosureOrAnotherUnitsHolidayDoesNotChangeTheRate() {
        OrgUnit library = OrgUnit.builder().name("Library").build();
        library.setId(40L);
        PublicHoliday libraryOnly = PublicHoliday.builder().holidayDate(WEDNESDAY).name("Library founders' day")
                .type(HolidayType.PUBLIC_HOLIDAY).units(new HashSet<>(Set.of(library))).build();
        PublicHoliday closure = PublicHoliday.builder().holidayDate(WEDNESDAY).name("End-of-year closure")
                .type(HolidayType.UNIVERSITY_CLOSURE).build();
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(WEDNESDAY, WEDNESDAY)).thenReturn(List.of(libraryOnly, closure));

        assertThat(service.create(hours(WEDNESDAY, "2"), tundeUser).dayType()).isEqualTo(OvertimeDayType.WEEKDAY);
    }

    @Test
    void aHolidayForAUnitAboveTheClaimantsCounts() {
        PublicHoliday estatesDay = PublicHoliday.builder().holidayDate(WEDNESDAY).name("Estates day")
                .type(HolidayType.PUBLIC_HOLIDAY).units(new HashSet<>(Set.of(estates))).build();
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(WEDNESDAY, WEDNESDAY)).thenReturn(List.of(estatesDay));

        assertThat(service.create(hours(WEDNESDAY, "2"), tundeUser).dayType()).isEqualTo(OvertimeDayType.PUBLIC_HOLIDAY);
    }

    @Test
    void claimsAreLimitedToTheMonthlyCap() {
        claim(WEDNESDAY, "30", OvertimeStatus.APPROVED);
        claim(WEDNESDAY.minusDays(1), "8", OvertimeStatus.PENDING);
        claim(WEDNESDAY.minusDays(2), "20", OvertimeStatus.REJECTED);
        claim(WEDNESDAY.minusDays(3), "20", OvertimeStatus.WITHDRAWN);
        claim(WEDNESDAY.minusMonths(1), "30", OvertimeStatus.PAID);

        assertThatThrownBy(() -> service.create(hours(WEDNESDAY.plusDays(1), "3"), tundeUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("This would bring overtime for December 2026 to 41 hours. The monthly limit is 40 hours (38 already claimed).");

        assertThat(service.create(hours(WEDNESDAY.plusDays(1), "2"), tundeUser).hours()).isEqualByComparingTo("2");
    }

    @Test
    void onlyServingNonAcademicStaffCanClaimWorkAlreadyDone() {
        assertThatThrownBy(() -> service.create(hours(TODAY.plusDays(1), "2"), tundeUser))
                .hasMessageContaining("already worked");
        assertThatThrownBy(() -> service.create(hours(TODAY.minusDays(91), "2"), tundeUser))
                .hasMessageContaining("within 90 days");
        assertThatThrownBy(() -> service.create(new ClaimRequest(WEDNESDAY, LocalTime.of(9, 0), null, null, false, "x"), tundeUser))
                .hasMessage("Give both a start and an end time");
        assertThatThrownBy(() -> service.create(new ClaimRequest(WEDNESDAY, null, null, null, false, "x"), tundeUser))
                .hasMessageContaining("number of hours");

        tunde.setCategory(StaffCategory.ACADEMIC);
        assertThatThrownBy(() -> service.create(hours(WEDNESDAY, "2"), tundeUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("non-academic");
        assertThat(store).isEmpty();
    }

    @Test
    void overlappingTimesOnTheSameDayAreRefused() {
        service.create(new ClaimRequest(WEDNESDAY, LocalTime.of(17, 0), LocalTime.of(20, 0), null, false, "Audit"), tundeUser);
        assertThatThrownBy(() -> service.create(new ClaimRequest(WEDNESDAY, LocalTime.of(19, 0), LocalTime.of(21, 0), null, false, "Audit"), tundeUser))
                .hasMessageContaining("already claimed overtime for part of this time");
        assertThat(service.create(new ClaimRequest(WEDNESDAY, LocalTime.of(20, 0), LocalTime.of(21, 0), null, false, "Audit"), tundeUser)
                .hours()).isEqualByComparingTo("1");
    }

    @Test
    void staffCanWithdrawOnlyTheirOwnClaimBeforeADecision() {
        OvertimeClaim pending = claim(WEDNESDAY, "2", OvertimeStatus.PENDING);
        OvertimeClaim approved = claim(SATURDAY, "2", OvertimeStatus.APPROVED);

        assertThatThrownBy(() -> service.withdraw(pending.getId(), outsider)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.withdraw(approved.getId(), tundeUser)).hasMessageContaining("Only a claim waiting");
        assertThat(service.withdraw(pending.getId(), tundeUser).status()).isEqualTo(OvertimeStatus.WITHDRAWN);
    }

    // ---- approval ----

    @Test
    void onlyTheHeadOfUnitDecides() {
        OvertimeClaim c = claim(WEDNESDAY, "2", OvertimeStatus.PENDING);

        assertThat(service.countAwaitingDecision(head)).isEqualTo(1);
        assertThat(service.countAwaitingDecision(payroll)).isZero();
        assertThatThrownBy(() -> service.approve(c.getId(), new DecisionRequest(null), outsider)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.approve(c.getId(), new DecisionRequest(null), payroll)).isInstanceOf(AccessDeniedException.class);

        ClaimResponse r = service.approve(c.getId(), new DecisionRequest("Thanks"), head);

        assertThat(r.status()).isEqualTo(OvertimeStatus.APPROVED);
        assertThat(r.decidedBy()).isEqualTo("Ngozi Eze");
        assertThat(r.decisionComment()).isEqualTo("Thanks");
        verify(notifications).notify(eq(tundeUser), contains("approved"), eq("/my-overtime"));
        assertThatThrownBy(() -> service.reject(c.getId(), new RejectRequest("No"), head)).hasMessageContaining("already been decided");
    }

    @Test
    void theNearestHeadAboveDecides_andPayrollStaffWhenThereIsNone() {
        works.setHead(deputy);
        OvertimeClaim c = claim(WEDNESDAY, "2", OvertimeStatus.PENDING);
        assertThat(service.countAwaitingDecision(deputy)).isEqualTo(1);
        assertThat(service.countAwaitingDecision(head)).isZero();

        // A head claiming for themself goes to the head above.
        works.setHead(tundeUser);
        assertThat(service.countAwaitingDecision(head)).isEqualTo(1);

        works.setHead(null);
        estates.setHead(null);
        assertThat(service.countAwaitingDecision(payroll)).isEqualTo(1);
        assertThat(service.reject(c.getId(), new RejectRequest("Not pre-approved"), payroll).status()).isEqualTo(OvertimeStatus.REJECTED);
        verify(notifications).notify(eq(tundeUser), contains("Not pre-approved"), eq("/my-overtime"));
    }

    @Test
    void approvalRechecksTheCapAgainstApprovedHours() {
        settings.setMonthlyCapHours(new BigDecimal("10"));
        claim(WEDNESDAY, "6", OvertimeStatus.PAID);
        OvertimeClaim first = claim(WEDNESDAY.minusDays(1), "3", OvertimeStatus.PENDING);
        OvertimeClaim second = claim(WEDNESDAY.minusDays(2), "3", OvertimeStatus.PENDING);

        service.approve(first.getId(), null, head);

        assertThatThrownBy(() -> service.approve(second.getId(), null, head))
                .hasMessageContaining("to 12 hours. The monthly limit is 10 hours");
        assertThat(second.getStatus()).isEqualTo(OvertimeStatus.PENDING);
    }

    // ---- payroll ----

    @Test
    void approvedClaimsArePaidInTheNextRunAndNeverAgain() {
        PayrollService payrollService = new PayrollService(scales, components, runs, payslips, staffProfiles,
                List.of(new OvertimePayslipContributor(service)), events);
        when(staffProfiles.findAll()).thenReturn(List.of(tunde));
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
        Map<String, PayrollRun> runStore = new HashMap<>();
        when(runs.findByPeriod(any())).thenAnswer(inv -> Optional.ofNullable(runStore.get(inv.<String>getArgument(0))));
        when(runs.save(any())).thenAnswer(inv -> {
            PayrollRun r = inv.getArgument(0);
            if (r.getId() == null) r.setId(500L + runStore.size());
            runStore.put(r.getPeriod(), r);
            return r;
        });
        when(runs.findById(anyLong())).thenAnswer(inv -> runStore.values().stream()
                .filter(r -> r.getId().equals(inv.getArgument(0))).findFirst());
        Map<Long, List<Payslip>> slips = new HashMap<>();
        when(payslips.save(any())).thenAnswer(inv -> {
            Payslip p = inv.getArgument(0);
            p.setId(900L + slips.values().stream().mapToInt(List::size).sum());
            slips.computeIfAbsent(p.getRun().getId(), k -> new ArrayList<>()).add(p);
            return p;
        });
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(any()))
                .thenAnswer(inv -> slips.getOrDefault(inv.<PayrollRun>getArgument(0).getId(), List.of()));

        OvertimeClaim weekday = claim(WEDNESDAY, "3", OvertimeStatus.APPROVED);
        claim(SATURDAY, "2", OvertimeStatus.APPROVED).setDayType(OvertimeDayType.WEEKEND);
        claim(WEDNESDAY, "5", OvertimeStatus.PENDING);
        claim(LocalDate.of(2027, 1, 2), "4", OvertimeStatus.APPROVED); // worked after December: not yet due

        var december = payrollService.generate(new GenerateRunRequest("2026-12"), payroll);
        Payslip slip = slips.get(december.id()).get(0);
        assertThat(slip.getLines()).extracting(PayslipLine::getName)
                .containsExactly("Overtime 16 Dec 2026 (3 h)", "Overtime 19 Dec 2026 (2 h)");
        assertThat(slip.getLines()).extracting(PayslipLine::getComponentType).containsOnly(ComponentType.ALLOWANCE);
        assertThat(slip.getGross()).isEqualByComparingTo("184500.00"); // 176,000 + 4,500 + 4,000

        PayrollRun decRun = runStore.get("2026-12");
        service.onPayrollFinalized(new PayrollRunFinalizedEvent(decRun.getId(), "2026-12", "femi@uni.edu"));
        // Finalizing again changes nothing.
        service.onPayrollFinalized(new PayrollRunFinalizedEvent(decRun.getId(), "2026-12", "femi@uni.edu"));

        assertThat(weekday.getStatus()).isEqualTo(OvertimeStatus.PAID);
        assertThat(weekday.getPaidAmount()).isEqualByComparingTo("4500.00");
        assertThat(weekday.getPaidPeriod()).isEqualTo("2026-12");
        assertThat(weekday.getPayrollRun()).isSameAs(decRun);
        assertThat(weekday.getPayslip()).isSameAs(slip);

        var january = payrollService.generate(new GenerateRunRequest("2027-01"), payroll);
        assertThat(slips.get(january.id()).get(0).getLines()).extracting(PayslipLine::getName)
                .containsExactly("Overtime 2 Jan 2027 (4 h)");
    }

    @Test
    void aRunThatWouldPayAClaimAlreadyPaidElsewhereCannotBeFinalized() {
        PayrollRun december = PayrollRun.builder().period("2026-12").build();
        december.setId(500L);
        PayrollRun january = PayrollRun.builder().period("2027-01").build();
        january.setId(501L);
        OvertimeClaim c = claim(WEDNESDAY, "3", OvertimeStatus.PAID);
        c.setPayrollRun(december);
        c.setPaidPeriod("2026-12");
        // A January draft generated before December was finalized still carries the claim.
        Payslip stale = Payslip.builder().run(january).staffProfile(tunde).build();
        stale.getLines().add(PayslipLine.builder().payslip(stale).name("Overtime").componentType(ComponentType.ALLOWANCE)
                .amount(new BigDecimal("4500.00")).reference(OvertimeService.REF + c.getId()).build());
        when(runs.findById(501L)).thenReturn(Optional.of(january));
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(january)).thenReturn(List.of(stale));

        assertThatThrownBy(() -> service.onPayrollFinalized(new PayrollRunFinalizedEvent(501L, "2027-01", "femi@uni.edu")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already paid in the 2026-12 payroll");
        assertThat(c.getPayrollRun()).isSameAs(december);
    }

    // ---- HR ----

    @Test
    void monthlyTotalsAreGroupedByUnit() {
        OvertimeClaim paid = claim(WEDNESDAY, "3", OvertimeStatus.PAID);
        paid.setPaidAmount(new BigDecimal("4500.00"));
        claim(SATURDAY, "2", OvertimeStatus.APPROVED);
        claim(WEDNESDAY, "1", OvertimeStatus.PENDING);
        claim(WEDNESDAY, "9", OvertimeStatus.REJECTED);
        when(claimRepo.findByWorkDateBetweenOrderByWorkDateDescIdDesc(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(store);

        MonthlyTotals totals = service.totals("2026-12");

        assertThat(totals.units()).hasSize(1);
        UnitTotal worksTotal = totals.units().get(0);
        assertThat(worksTotal.unitName()).isEqualTo("Works");
        assertThat(worksTotal.claims()).isEqualTo(3);
        assertThat(worksTotal.pendingHours()).isEqualByComparingTo("1");
        assertThat(worksTotal.approvedHours()).isEqualByComparingTo("2");
        assertThat(worksTotal.paidHours()).isEqualByComparingTo("3");
        assertThat(worksTotal.paidAmount()).isEqualByComparingTo("4500.00");
        assertThat(worksTotal.approvedUnpaidEstimate()).isEqualByComparingTo("3000.00");
        assertThat(totals.totalHours()).isEqualByComparingTo("5");
        assertThatThrownBy(() -> service.totals("2026-13")).hasMessage("Give the month as yyyy-MM");
    }

    @Test
    void hrSetsTheRates() {
        when(settingsRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        Settings saved = service.updateSettings(new SettingsRequest(new BigDecimal("1.25"), new BigDecimal("1.75"),
                new BigDecimal("2"), new BigDecimal("30"), new BigDecimal("160")), payroll);
        assertThat(saved.weekdayMultiplier()).isEqualByComparingTo("1.25");
        assertThat(saved.monthlyCapHours()).isEqualByComparingTo("30");
        assertThat(saved.updatedBy()).isEqualTo("femi@uni.edu");
        assertThat(OvertimeService.hourlyBasic(new BigDecimal("160000"), settings)).isEqualByComparingTo("1000.00");
    }
}
