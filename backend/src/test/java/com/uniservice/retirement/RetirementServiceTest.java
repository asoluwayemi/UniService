package com.uniservice.retirement;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.benefits.entity.PensionAccount;
import com.uniservice.benefits.entity.PensionBasis;
import com.uniservice.benefits.entity.PensionSettings;
import com.uniservice.benefits.repository.PensionAccountRepository;
import com.uniservice.benefits.service.BenefitsService;
import com.uniservice.benefits.service.PensionSettingsProvider;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.documents.service.StaffDocumentService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.dto.RetirementDtos.*;
import com.uniservice.retirement.entity.ChecklistItem;
import com.uniservice.retirement.entity.RetirementChecklistEntry;
import com.uniservice.retirement.entity.RetirementNotice;
import com.uniservice.retirement.repository.RetirementChecklistEntryRepository;
import com.uniservice.retirement.repository.RetirementNoticeRepository;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.retirement.service.RetirementService;
import com.uniservice.separation.dto.SeparationDtos.SubmitSeparationRequest;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.separation.service.SeparationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RetirementServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock private StaffProfileRepository staffProfiles;
    @Mock private PayslipRepository payslips;
    @Mock private PensionAccountRepository pensionAccounts;
    @Mock private PensionSettingsProvider pensionSettings;
    @Mock private BenefitsService benefits;
    @Mock private RetirementChecklistEntryRepository checklist;
    @Mock private RetirementNoticeRepository notices;
    @Mock private StaffDocumentService documents;
    @Mock private StaffDocumentRepository staffDocuments;
    @Mock private SeparationRequestRepository separations;
    @Mock private SeparationService separationService;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private final RetirementProperties props = new RetirementProperties();
    private final List<RetirementNotice> sentNotices = new ArrayList<>();
    private final List<RetirementChecklistEntry> entries = new ArrayList<>();
    private final List<StaffProfile> inService = new ArrayList<>();
    private User hr;

    @BeforeEach
    void setUp() {
        hr = user(900L, "hr.officer");
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(inService);
        when(pensionSettings.get()).thenReturn(PensionSettings.builder().employeeRate(new BigDecimal("8.00"))
                .employerRate(new BigDecimal("10.00")).basis(PensionBasis.BASIC_AND_ALLOWANCES)
                .gratuityMonthsPerYear(BigDecimal.ONE).gratuityMinYears(5).build());
        when(pensionAccounts.findByStaffProfile(any())).thenReturn(Optional.empty());
        when(separations.findByStaffProfileOrderByCreatedAtDesc(any())).thenReturn(List.of());
        when(payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(any(), eq(RunStatus.FINALIZED))).thenReturn(List.of());
        // In-memory notices and checklist.
        when(notices.existsByStaffProfileAndRetirementDateAndMonthsBefore(any(), any(), anyInt())).thenAnswer(inv -> sentNotices.stream()
                .anyMatch(n -> n.getStaffProfile() == inv.getArgument(0) && n.getRetirementDate().equals(inv.getArgument(1))
                        && n.getMonthsBefore() == (int) inv.getArgument(2)));
        when(notices.save(any(RetirementNotice.class))).thenAnswer(inv -> { sentNotices.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(checklist.findByStaffProfile(any())).thenAnswer(inv -> entries.stream().filter(e -> e.getStaffProfile() == inv.getArgument(0)).toList());
        when(checklist.findByStaffProfileAndItem(any(), any())).thenAnswer(inv -> entries.stream()
                .filter(e -> e.getStaffProfile() == inv.getArgument(0) && e.getItem() == inv.getArgument(1)).findFirst());
        when(checklist.findByStaffProfileInAndDoneTrue(any())).thenAnswer(inv -> {
            Collection<StaffProfile> staff = inv.getArgument(0);
            return entries.stream().filter(e -> e.isDone() && staff.contains(e.getStaffProfile())).toList();
        });
        when(checklist.save(any(RetirementChecklistEntry.class))).thenAnswer(inv -> {
            RetirementChecklistEntry e = inv.getArgument(0);
            if (!entries.contains(e)) entries.add(e);
            return e;
        });
    }

    private RetirementService service(LocalDate today) {
        Clock clock = Clock.fixed(today.atTime(8, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new RetirementService(new RetirementRule(props), props, staffProfiles, payslips, pensionAccounts,
                pensionSettings, benefits, checklist, notices, documents, staffDocuments, separations, separationService,
                users, notifications, clock);
    }

    private static User user(Long id, String username) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName("First" + id);
        u.setLastName("Last");
        return u;
    }

    /** A non-academic staff member who retires at 65 (first appointed late enough that age comes first). */
    private StaffProfile staff(long id, LocalDate retiresOn, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(user(id, "staff" + id)).staffNumber("S-" + id)
                .category(StaffCategory.NON_ACADEMIC).designation("Senior Technologist")
                .employmentType(EmploymentType.FULL_TIME).employmentStatus(EmploymentStatus.ACTIVE)
                .dateOfBirth(retiresOn.minusYears(65)).dateOfFirstAppointment(retiresOn.minusYears(20))
                .dateOfHire(retiresOn.minusYears(20)).orgUnit(unit).build();
        p.setId(id);
        when(staffProfiles.findById(id)).thenReturn(Optional.of(p));
        when(staffProfiles.findByUser(p.getUser())).thenReturn(Optional.of(p));
        inService.add(p);
        return p;
    }

    private static OrgUnit unit(long id, String name, OrgUnit parent, User head) {
        OrgUnit u = OrgUnit.builder().name(name).code("U" + id).parent(parent).head(head).build();
        u.setId(id);
        return u;
    }

    private static Payslip slip(String period, String employee, String employer) {
        PayrollRun run = PayrollRun.builder().period(period).status(RunStatus.FINALIZED).build();
        return Payslip.builder().run(run).basic(BigDecimal.ZERO).gross(BigDecimal.ZERO).totalDeductions(BigDecimal.ZERO)
                .net(BigDecimal.ZERO).pensionEmployee(new BigDecimal(employee)).pensionEmployer(new BigDecimal(employer)).build();
    }

    // ---- milestone notices ----

    @Test
    void milestoneNotices_goToTheStaffMemberAndTheirHead_onceForEachMilestone() {
        User head = user(500L, "hod");
        StaffProfile p = staff(1, LocalDate.of(2027, 3, 15), unit(10, "Physics", null, head));

        // 9.5 months ahead: the 12 month milestone (2026-03-15) has been reached.
        assertThat(service(TODAY).sendMilestoneNotices()).isEqualTo(1);
        verify(notifications).notify(eq(p.getUser()), contains("due to retire on 2027-03-15"), eq("/my-retirement"));
        verify(notifications).notify(eq(head), contains("S-1) is due to retire on 2027-03-15"), isNull());
        verify(notifications).notify(eq(hr), contains("1 staff member has been told"), eq("/retirements"));
        assertThat(sentNotices).singleElement().satisfies(n -> {
            assertThat(n.getMonthsBefore()).isEqualTo(12);
            assertThat(n.isSent()).isTrue();
        });

        // The same day again, and a month later: nothing new.
        clearInvocations(notifications);
        assertThat(service(TODAY).sendMilestoneNotices()).isZero();
        assertThat(service(TODAY.plusMonths(1)).sendMilestoneNotices()).isZero();
        verifyNoInteractions(notifications);

        // Six months ahead, then three months ahead: one notice each, once.
        assertThat(service(LocalDate.of(2026, 9, 15)).sendMilestoneNotices()).isEqualTo(1);
        assertThat(service(LocalDate.of(2026, 10, 1)).sendMilestoneNotices()).isZero();
        assertThat(service(LocalDate.of(2026, 12, 20)).sendMilestoneNotices()).isEqualTo(1);
        assertThat(service(LocalDate.of(2027, 1, 20)).sendMilestoneNotices()).isZero();
        assertThat(sentNotices).extracting(RetirementNotice::getMonthsBefore).containsExactly(12, 6, 3);
        verify(notifications, times(2)).notify(eq(p.getUser()), contains("due to retire on 2027-03-15"), any());
    }

    @Test
    void someoneAddedLate_getsOnlyTheNearestMilestone_andTheEarlierOnesAreNeverSentAfterwards() {
        StaffProfile p = staff(2, LocalDate.of(2026, 8, 10), null);

        assertThat(service(TODAY).sendMilestoneNotices()).isEqualTo(1);
        verify(notifications, times(1)).notify(eq(p.getUser()), contains("in 2 months"), any());
        assertThat(sentNotices).extracting(RetirementNotice::getMonthsBefore, RetirementNotice::isSent)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(12, false),
                        org.assertj.core.groups.Tuple.tuple(6, false), org.assertj.core.groups.Tuple.tuple(3, true));

        clearInvocations(notifications);
        assertThat(service(TODAY.plusDays(20)).sendMilestoneNotices()).isZero();
        verifyNoInteractions(notifications);
    }

    @Test
    void aCorrectedRetirementDate_startsTheMilestonesAgain_butPastDatesAndContractStaffGetNone() {
        StaffProfile p = staff(3, LocalDate.of(2027, 3, 1), null);
        service(TODAY).sendMilestoneNotices();
        p.setDateOfBirth(LocalDate.of(1962, 2, 1)); // HR corrects the date of birth: retires 2027-02-01 now

        assertThat(service(TODAY.plusDays(1)).sendMilestoneNotices()).isEqualTo(1);
        verify(notifications).notify(eq(p.getUser()), contains("2027-02-01"), any());

        inService.clear();
        staff(4, LocalDate.of(2026, 5, 1), null); // already past
        StaffProfile contract = staff(5, LocalDate.of(2026, 9, 1), null);
        contract.setEmploymentType(EmploymentType.CONTRACT);
        clearInvocations(notifications);
        assertThat(service(TODAY).sendMilestoneNotices()).isZero();
        verifyNoInteractions(notifications);
    }

    @Test
    void theHead_isTheNearestUnitHeadWhoIsSomeoneElse() {
        User dean = user(600L, "dean");
        StaffProfile hod = staff(6, LocalDate.of(2026, 11, 1), null);
        hod.setOrgUnit(unit(11, "Chemistry", unit(12, "Faculty of Science", null, dean), hod.getUser()));

        service(TODAY).sendMilestoneNotices();
        verify(notifications).notify(eq(dean), contains("S-6"), isNull());
        verify(notifications, never()).notify(eq(hod.getUser()), contains("Please plan the handover"), any());
    }

    // ---- HR list ----

    @Test
    void retirementsAhead_flagsStaffPastTheirDateWhoAreStillServing_andFiltersByUnitAndCategory() {
        OrgUnit faculty = unit(20, "Faculty of Science", null, null);
        OrgUnit physics = unit(21, "Physics", faculty, null);
        OrgUnit bursary = unit(22, "Bursary", null, null);
        StaffProfile overdue = staff(7, LocalDate.of(2026, 1, 15), physics);
        StaffProfile soon = staff(8, LocalDate.of(2026, 8, 1), bursary);
        StaffProfile later = staff(9, LocalDate.of(2027, 9, 1), physics);
        later.setCategory(StaffCategory.ACADEMIC);
        StaffProfile unknown = staff(10, LocalDate.of(2030, 1, 1), physics);
        unknown.setDateOfBirth(null);
        unknown.setDateOfFirstAppointment(null);
        unknown.setDateOfHire(null);
        when(separations.findByStaffProfileOrderByCreatedAtDesc(soon)).thenReturn(List.of(exit(soon, SeparationStatus.APPROVED)));

        RetirementsAhead six = service(TODAY).ahead(6, null, null);
        assertThat(six.rows()).extracting(RetirementRow::staffProfileId).containsExactly(7L, 8L);
        assertThat(six.pastDue()).isEqualTo(1);
        assertThat(six.missingDates()).isEqualTo(1);
        RetirementRow first = six.rows().get(0);
        assertThat(first.pastDue()).isTrue();
        assertThat(first.daysLeft()).isNegative();
        assertThat(first.canStartCase()).isTrue();
        assertThat(six.rows().get(1).exitStatus()).isEqualTo("APPROVED");
        assertThat(six.rows().get(1).canStartCase()).as("exit already open").isFalse();

        // The faculty includes its departments.
        assertThat(service(TODAY).ahead(24, 20L, null).rows()).extracting(RetirementRow::staffProfileId).containsExactly(7L, 9L);
        assertThat(service(TODAY).ahead(24, null, StaffCategory.ACADEMIC).rows()).extracting(RetirementRow::staffProfileId).containsExactly(9L);
        assertThatThrownBy(() -> service(TODAY).ahead(5, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void csvExport_hasOneRowPerStaffMember_withSafeCells() {
        StaffProfile p = staff(11, LocalDate.of(2026, 9, 1), unit(30, "Works, Services", null, null));
        p.getUser().setFirstName("=cmd");
        String csv = new String(service(TODAY).aheadCsv(12, null, null), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Staff number,Name,");
        assertThat(csv).contains("S-11,'=cmd Last,Senior Technologist,\"Works, Services\",NON_ACADEMIC,1961-09-01");
        assertThat(csv.lines()).hasSize(2);
    }

    @Test
    void pendingActions_showHrThePastDueCount_andRemindStaffNearRetirementOfTheirChecklist() {
        StaffProfile overdue = staff(12, LocalDate.of(2026, 3, 1), null);
        StaffProfile near = staff(13, LocalDate.of(2026, 12, 1), null);

        List<PendingAction> forHr = service(TODAY).pendingActions(hr, Set.of("RETIREMENT_MANAGE"));
        assertThat(forHr).singleElement().satisfies(a -> {
            assertThat(a.title()).contains("past their retirement date");
            assertThat(a.count()).isEqualTo(1);
        });
        assertThat(service(TODAY).pendingActions(near.getUser(), Set.of())).singleElement()
                .satisfies(a -> assertThat(a.detail()).startsWith("0 of 6 gathered"));
        assertThat(overdue).isNotNull();
    }

    // ---- starting the case ----

    @Test
    void startCase_opensARetirementExit_whenRetirementIsNearOrPast_only() {
        StaffProfile near = staff(14, LocalDate.of(2026, 10, 1), null);
        StaffProfile past = staff(15, LocalDate.of(2026, 2, 1), null);
        StaffProfile far = staff(16, LocalDate.of(2029, 1, 1), null);
        RetirementService service = service(TODAY);

        service.startCase(14L, null, hr);
        ArgumentCaptor<SubmitSeparationRequest> req = ArgumentCaptor.forClass(SubmitSeparationRequest.class);
        verify(separationService).initiate(eq(14L), req.capture(), eq(hr));
        assertThat(req.getValue().separationType()).isEqualTo(SeparationType.RETIREMENT);
        assertThat(req.getValue().lastWorkingDay()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(req.getValue().reason()).contains("Statutory retirement on 2026-10-01");

        service.startCase(15L, new StartCaseRequest(null, null), hr);
        verify(separationService).initiate(eq(15L), argThat(r -> r.lastWorkingDay().equals(TODAY)), eq(hr));

        assertThatThrownBy(() -> service.startCase(16L, null, hr)).hasMessageContaining("more than 12 months away");
        assertThat(near).isNotNull();
        assertThat(past).isNotNull();
        assertThat(far).isNotNull();
    }

    // ---- my retirement ----

    @Test
    void myRetirement_showsTheCountdown_contributionTotalsFromPayroll_andTheRsa() {
        StaffProfile p = staff(17, LocalDate.of(2029, 9, 15), null);
        when(pensionAccounts.findByStaffProfile(p)).thenReturn(Optional.of(PensionAccount.builder().staffProfile(p)
                .pfaName("Example Pensions").rsaPin("PEN100123456789").build()));
        when(payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(p, RunStatus.FINALIZED)).thenReturn(List.of(
                slip("2026-05", "16000.00", "20000.00"),
                slip("2026-04", "16000.00", "20000.00"),
                slip("2026-03", "0.00", "0.00"), // no RSA that month: not counted
                slip("2025-12", "12000.00", "15000.00")));

        RetirementSummary s = service(TODAY).mine(p.getUser(), null, null);
        assertThat(s.retirement().retirementDate()).isEqualTo(LocalDate.of(2029, 9, 15));
        assertThat(s.retirement().yearsLeft()).isEqualTo(3);
        assertThat(s.retirement().monthsLeft()).isEqualTo(3);
        assertThat(s.retirement().totalMonthsLeft()).isEqualTo(39);
        assertThat(s.retirement().pastDue()).isFalse();
        assertThat(s.retirement().rule()).contains("whichever is earlier");
        assertThat(s.pension().rsaPin()).isEqualTo("PEN100123456789");

        ContributionSummary c = s.contributions();
        assertThat(c.employeeToDate()).isEqualByComparingTo("44000");
        assertThat(c.employerToDate()).isEqualByComparingTo("55000");
        assertThat(c.totalToDate()).isEqualByComparingTo("99000");
        assertThat(c.monthsContributed()).isEqualTo(3);
        assertThat(c.firstPeriod()).isEqualTo("2025-12");
        assertThat(c.lastPeriod()).isEqualTo("2026-05");
        assertThat(c.lastMonthlyContribution()).isEqualByComparingTo("36000");
        assertThat(c.employeeRate()).isEqualByComparingTo("8");
        assertThat(c.employerRate()).isEqualByComparingTo("10");
        assertThat(c.byYear()).extracting(YearTotal::year, YearTotal::total)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2026, new BigDecimal("72000.00")),
                        org.assertj.core.groups.Tuple.tuple(2025, new BigDecimal("27000.00")));
        assertThat(s.checklist()).hasSize(ChecklistItem.values().length);
    }

    @Test
    void projection_usesTheAssumedReturn_andTheStatementBalanceWhenGiven() {
        StaffProfile p = staff(18, TODAY.plusMonths(24), null);
        when(payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(p, RunStatus.FINALIZED))
                .thenReturn(List.of(slip("2026-05", "8000.00", "10000.00")));

        Projection flat = service(TODAY).mine(p.getUser(), BigDecimal.ZERO, null).projection();
        assertThat(flat.monthsToRetirement()).isEqualTo(24);
        assertThat(flat.startingBalance()).isEqualByComparingTo("18000");
        assertThat(flat.balanceFromStatement()).isFalse();
        assertThat(flat.projectedBalance()).isEqualByComparingTo("450000.00"); // 18,000 + 24 x 18,000
        assertThat(flat.note()).contains("Estimate only");

        Projection withStatement = service(TODAY).mine(p.getUser(), new BigDecimal("10"), new BigDecimal("1000000")).projection();
        assertThat(withStatement.balanceFromStatement()).isTrue();
        // 1,000,000 grows by 10% a year for two years = 1,210,000, plus the contributions with their growth.
        assertThat(withStatement.projectedBalance()).isBetween(new BigDecimal("1680000"), new BigDecimal("1690000"));
        assertThat(service(TODAY).mine(p.getUser(), null, null).projection().annualReturnPercent()).isEqualByComparingTo("10");

        assertThatThrownBy(() -> service(TODAY).mine(p.getUser(), new BigDecimal("45"), null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service(TODAY).mine(p.getUser(), null, new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pastDueOrUnknownDates_haveNoProjection_andSayWhy() {
        StaffProfile past = staff(19, LocalDate.of(2026, 1, 1), null);
        RetirementSummary s = service(TODAY).mine(past.getUser(), null, null);
        assertThat(s.retirement().pastDue()).isTrue();
        assertThat(s.projection()).isNull();

        StaffProfile unknown = staff(20, LocalDate.of(2030, 1, 1), null);
        unknown.setDateOfBirth(null);
        unknown.setDateOfFirstAppointment(null);
        unknown.setDateOfHire(null);
        RetirementSummary u = service(TODAY).mine(unknown.getUser(), null, null);
        assertThat(u.retirement().retirementDate()).isNull();
        assertThat(u.retirement().missing()).contains("not recorded");
    }

    @Test
    void checklist_canBeTickedAndUnticked() {
        StaffProfile p = staff(21, LocalDate.of(2027, 1, 1), null);
        RetirementService service = service(TODAY);

        RetirementSummary ticked = service.tick(p.getUser(), ChecklistItem.BIRTH_CERTIFICATE, true);
        assertThat(ticked.checklistDone()).isEqualTo(1);
        assertThat(ticked.checklist().get(0).done()).isTrue();
        assertThat(ticked.checklist().get(0).doneAt()).isNotNull();

        assertThat(service.tick(p.getUser(), ChecklistItem.BIRTH_CERTIFICATE, false).checklistDone()).isZero();
        assertThat(entries).hasSize(1);
    }

    private static SeparationRequest exit(StaffProfile p, SeparationStatus status) {
        SeparationRequest r = SeparationRequest.builder().staffProfile(p).separationType(SeparationType.RETIREMENT)
                .status(status).lastWorkingDay(TODAY).build();
        r.setId(99L);
        return r;
    }
}
