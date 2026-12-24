package com.uniservice.sabbatical.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.sabbatical.dto.SabbaticalDtos.*;
import com.uniservice.sabbatical.entity.*;
import com.uniservice.sabbatical.repository.SabbaticalApplicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SabbaticalServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private SabbaticalApplicationRepository applications;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private LeaveRequestRepository leaves;
    @Mock private UserRepository users;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private SabbaticalService service;
    private User adaUser, head, dean, hr, stranger;
    private StaffProfile ada;
    private final List<SabbaticalApplication> history = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new SabbaticalService(applications, staffProfiles, leaves, users, storage, notifications,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "Ada", "Obi");
        head = user(6L, "Bayo", "Ade");
        dean = user(7L, "Chika", "Eze");
        hr = user(9L, "Hauwa", "Bello");
        stranger = user(11L, "Tunde", "Lawal");
        OrgUnit faculty = OrgUnit.builder().name("Faculty of Science").type(OrgUnitType.FACULTY).head(dean).build();
        faculty.setId(100L);
        OrgUnit dept = OrgUnit.builder().name("Physics").type(OrgUnitType.DEPARTMENT).head(head).parent(faculty).build();
        dept.setId(101L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").orgUnit(dept).category(StaffCategory.ACADEMIC)
                .confirmedOn(LocalDate.of(2015, 1, 1)).dateOfHire(LocalDate.of(2014, 1, 6))
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(10L);
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(applications.findByStaffProfileOrderByStartDateDescIdDesc(ada)).thenReturn(history);
        lenient().when(applications.save(any())).thenAnswer(inv -> {
            SabbaticalApplication a = inv.getArgument(0);
            if (a.getId() == null) a.setId(40L);
            return a;
        });
        lenient().when(leaves.save(any())).thenAnswer(inv -> {
            LeaveRequest l = inv.getArgument(0);
            l.setId(77L);
            return l;
        });
        lenient().when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
    }

    // ---- durations and eligibility ----

    @Test
    void monthsCountPartMonthsAsWhole() {
        assertThat(SabbaticalService.months(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31))).isEqualTo(12);
        assertThat(SabbaticalService.months(LocalDate.of(2027, 1, 15), LocalDate.of(2027, 2, 20))).isEqualTo(2);
        assertThat(SabbaticalService.months(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31))).isEqualTo(1);
    }

    @Test
    void sabbaticalNeedsSixYearsSinceAppointmentAndAConfirmedAppointment() {
        Eligibility ok = SabbaticalService.eligibility(ada, List.of(), TODAY);
        assertThat(ok.sabbaticalEligible()).isTrue();
        assertThat(ok.sabbaticalEligibleFrom()).isEqualTo(LocalDate.of(2020, 1, 6));
        assertThat(ok.yearsOfService()).isGreaterThan(12);

        ada.setDateOfHire(LocalDate.of(2021, 9, 1));
        Eligibility tooSoon = SabbaticalService.eligibility(ada, List.of(), TODAY);
        assertThat(tooSoon.sabbaticalEligible()).isFalse();
        assertThat(tooSoon.sabbaticalEligibleFrom()).isEqualTo(LocalDate.of(2027, 9, 1));
        assertThat(tooSoon.sabbaticalReasons()).anyMatch(r -> r.contains("6 years"));
        // A study fellowship has no service requirement.
        assertThat(tooSoon.studyEligible()).isTrue();
        // ... and on the day the six years are up, a sabbatical starting then is allowed.
        assertThat(SabbaticalService.eligibility(ada, List.of(), LocalDate.of(2027, 9, 1)).sabbaticalEligible()).isTrue();

        ada.setConfirmedOn(null);
        Eligibility unconfirmed = SabbaticalService.eligibility(ada, List.of(), LocalDate.of(2030, 1, 1));
        assertThat(unconfirmed.sabbaticalEligible()).isFalse();
        assertThat(unconfirmed.studyEligible()).isFalse();
        assertThat(unconfirmed.sabbaticalReasons()).contains("Your appointment has not been confirmed");
    }

    @Test
    void serviceIsCountedFromReturnFromTheLastSabbatical() {
        SabbaticalApplication last = app(SabbaticalKind.SABBATICAL, SabbaticalStatus.APPROVED, LocalDate.of(2022, 9, 1), LocalDate.of(2023, 8, 31));
        last.setResumptionDate(LocalDate.of(2023, 9, 4));

        Eligibility e = SabbaticalService.eligibility(ada, List.of(last), TODAY);

        assertThat(e.serviceCountedFrom()).isEqualTo(LocalDate.of(2023, 9, 4));
        assertThat(e.sabbaticalEligible()).isFalse();
        assertThat(e.sabbaticalEligibleFrom()).isEqualTo(LocalDate.of(2029, 9, 4));
        assertThat(e.sabbaticalReasons()).anyMatch(r -> r.contains("last sabbatical"));
    }

    @Test
    void nonAcademicStaffAndStaffWithSomethingInProgressCannotApply() {
        ada.setCategory(StaffCategory.NON_ACADEMIC);
        assertThat(SabbaticalService.eligibility(ada, List.of(), TODAY).sabbaticalReasons()).anyMatch(r -> r.contains("academic staff"));

        ada.setCategory(StaffCategory.ACADEMIC);
        SabbaticalApplication pending = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.PENDING_DEAN, TODAY.plusMonths(3), TODAY.plusMonths(27));
        Eligibility e = SabbaticalService.eligibility(ada, List.of(pending), TODAY);
        assertThat(e.studyEligible()).isFalse();
        assertThat(e.sabbaticalEligible()).isFalse();
    }

    @Test
    void anUnservedBondBlocksAnotherStudyFellowship() {
        SabbaticalApplication earlier = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2023, 1, 1), LocalDate.of(2024, 12, 31));
        earlier.setBondMonths(48);
        earlier.setResumptionDate(LocalDate.of(2025, 1, 6));

        Eligibility e = SabbaticalService.eligibility(ada, List.of(earlier), TODAY);

        assertThat(e.studyEligible()).isFalse();
        assertThat(e.studyReasons()).anyMatch(r -> r.contains("owe 25 months"));
    }

    // ---- applying ----

    @Test
    void applicationGoesToHeadOfDepartmentWithTheDeanFixedForTheNextStep() {
        ApplicationResponse r = service.apply(adaUser, input(SabbaticalKind.SABBATICAL, null, LocalDate.of(2027, 2, 1), LocalDate.of(2028, 1, 31)), null);

        assertThat(r.status()).isEqualTo(SabbaticalStatus.PENDING_HEAD);
        assertThat(r.months()).isEqualTo(12);
        assertThat(r.headApproverName()).isEqualTo("Bayo Ade");
        assertThat(r.deanApproverName()).isEqualTo("Chika Eze");
        verify(notifications).notify(eq(head), contains("sabbatical leave at University of Ghana"), eq("/sabbatical/approvals"));
    }

    @Test
    void headOfDepartmentApplyingGoesStraightToTheDean() {
        OrgUnit dept = ada.getOrgUnit();
        dept.setHead(adaUser);

        ApplicationResponse r = service.apply(adaUser, input(SabbaticalKind.SABBATICAL, null, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 7, 31)), null);

        assertThat(r.status()).isEqualTo(SabbaticalStatus.PENDING_DEAN);
        assertThat(r.headApproverName()).isNull();
        verify(notifications).notify(eq(dean), anyString(), eq("/sabbatical/approvals"));
    }

    @Test
    void applicationRulesAreChecked() {
        assertThatThrownBy(() -> service.apply(adaUser, input(SabbaticalKind.SABBATICAL, null, LocalDate.of(2027, 2, 1), LocalDate.of(2028, 2, 15)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at most 12 months");
        assertThatThrownBy(() -> service.apply(adaUser, input(SabbaticalKind.STUDY_FELLOWSHIP, " ", LocalDate.of(2027, 2, 1), LocalDate.of(2029, 1, 31)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("programme");
        assertThatThrownBy(() -> service.apply(adaUser, input(SabbaticalKind.SABBATICAL, null, TODAY.minusDays(1), TODAY.plusMonths(6)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("past");

        ada.setDateOfHire(LocalDate.of(2022, 1, 1));
        assertThatThrownBy(() -> service.apply(adaUser, input(SabbaticalKind.SABBATICAL, null, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 7, 31)), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cannot apply yet");
        verify(applications, never()).save(any());
    }

    // ---- approval order and who may approve ----

    @Test
    void approvalRunsHeadThenDeanThenHrAndRecordsStudyLeaveAndTheBond() {
        SabbaticalApplication a = pendingStudy();

        assertThatThrownBy(() -> service.finalDecide(40L, new Decision(true, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("head of department");
        assertThatThrownBy(() -> service.review(40L, new Decision(true, null), dean)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.review(40L, new Decision(true, null), stranger)).isInstanceOf(AccessDeniedException.class);

        assertThat(service.review(40L, new Decision(true, "Strongly supported"), head).status()).isEqualTo(SabbaticalStatus.PENDING_DEAN);
        assertThatThrownBy(() -> service.review(40L, new Decision(true, null), head)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.finalDecide(40L, new Decision(true, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dean");

        assertThat(service.review(40L, new Decision(true, null), dean).status()).isEqualTo(SabbaticalStatus.PENDING_HR);
        ApplicationResponse done = service.finalDecide(40L, new Decision(true, "Approved by A&PC"), hr);

        assertThat(done.status()).isEqualTo(SabbaticalStatus.APPROVED);
        assertThat(a.getBondMonths()).isEqualTo(48); // 24 months of study, served twice over
        assertThat(done.bond().monthsOwed()).isEqualTo(48);
        assertThat(done.bond().signed()).isFalse();
        ArgumentCaptor<LeaveRequest> leave = ArgumentCaptor.forClass(LeaveRequest.class);
        verify(leaves).save(leave.capture());
        assertThat(leave.getValue().getLeaveType()).isEqualTo(LeaveType.STUDY);
        assertThat(leave.getValue().getStatus()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(leave.getValue().getStartDate()).isEqualTo(a.getStartDate());
        assertThat(done.leaveRequestId()).isEqualTo(77L);
        verify(notifications).notify(eq(adaUser), contains("bond to serve 48 months"), eq("/my-sabbatical"));
    }

    @Test
    void approvedSabbaticalHasNoBond() {
        SabbaticalApplication a = app(SabbaticalKind.SABBATICAL, SabbaticalStatus.PENDING_HR, LocalDate.of(2027, 2, 1), LocalDate.of(2028, 1, 31));
        stub(a);

        ApplicationResponse r = service.finalDecide(40L, new Decision(true, null), hr);

        assertThat(a.getBondMonths()).isNull();
        assertThat(r.bond()).isNull();
    }

    @Test
    void nobodyDecidesTheirOwnApplicationAndRefusalsNeedAReason() {
        SabbaticalApplication a = pendingStudy();
        a.setStatus(SabbaticalStatus.PENDING_HR);
        assertThatThrownBy(() -> service.finalDecide(40L, new Decision(true, null), adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.finalDecide(40L, new Decision(false, " "), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reason");

        assertThat(service.finalDecide(40L, new Decision(false, "No funding this session"), hr).status()).isEqualTo(SabbaticalStatus.REJECTED);
        verify(leaves, never()).save(any());
    }

    @Test
    void headCanTurnDownAndOnlyPendingApplicationsCanBeWithdrawn() {
        pendingStudy();
        assertThat(service.review(40L, new Decision(false, "Teaching cover not arranged"), head).status()).isEqualTo(SabbaticalStatus.REJECTED);
        assertThatThrownBy(() -> service.withdraw(40L, adaUser)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- bond and return of service ----

    @Test
    void returnOfServiceIsCountedFromResumption() {
        SabbaticalApplication a = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2023, 7, 1), LocalDate.of(2024, 12, 31));
        a.setBondMonths(36);

        ServiceBond before = SabbaticalService.bond(a, TODAY);
        assertThat(before.monthsOwed()).isEqualTo(36);
        assertThat(before.servedUntil()).isNull();

        a.setResumptionDate(LocalDate.of(2025, 1, 6));
        ServiceBond now = SabbaticalService.bond(a, TODAY);
        assertThat(now.servedUntil()).isEqualTo(LocalDate.of(2028, 1, 6));
        assertThat(now.monthsServed()).isEqualTo(23);
        assertThat(now.monthsOwed()).isEqualTo(13);
        assertThat(now.served()).isFalse();
        assertThat(now.leftOwing()).isFalse();

        ServiceBond later = SabbaticalService.bond(a, LocalDate.of(2028, 1, 6));
        assertThat(later.served()).isTrue();
        assertThat(later.monthsOwed()).isZero();

        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThat(SabbaticalService.bond(a, TODAY).leftOwing()).isTrue();
    }

    @Test
    void bondOwedNoteIsForExitClearanceOnlyWhileServiceIsOwed() {
        SabbaticalApplication a = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2023, 7, 1), LocalDate.of(2024, 12, 31));
        a.setBondMonths(36);
        a.setResumptionDate(LocalDate.of(2025, 1, 6));
        history.add(a);

        assertThat(service.bondOwedNote(ada)).hasValueSatisfying(n -> assertThat(n).startsWith("Owes bond: 13 month(s)"));

        a.setResumptionDate(LocalDate.of(2021, 1, 4));
        assertThat(service.bondOwedNote(ada)).isEmpty();
    }

    @Test
    void hrRecordsTheSignedBondAndTheResumption() {
        SabbaticalApplication a = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2025, 1, 6), LocalDate.of(2026, 12, 18));
        a.setBondMonths(48);
        LeaveRequest leave = LeaveRequest.builder().leaveType(LeaveType.STUDY).build();
        a.setLeaveRequest(leave);
        stub(a);
        assertThatThrownBy(() -> service.recordBond(40L, TODAY, null, hr)).hasMessageContaining("Upload");
        MockMultipartFile file = new MockMultipartFile("file", "bond.pdf", "application/pdf", new byte[]{1});
        StoredDocument stored = StoredDocument.builder().originalFilename("bond.pdf").sizeBytes(1).build();
        when(storage.store(file, hr)).thenReturn(stored);

        ApplicationResponse withBond = service.recordBond(40L, LocalDate.of(2025, 1, 2), file, hr);
        assertThat(withBond.bond().signed()).isTrue();
        assertThat(withBond.bond().document().fileName()).isEqualTo("bond.pdf");

        assertThatThrownBy(() -> service.recordResumption(40L, TODAY.plusDays(1), hr)).hasMessageContaining("future");
        ApplicationResponse back = service.recordResumption(40L, LocalDate.of(2026, 12, 19), hr);
        assertThat(back.resumptionDate()).isEqualTo(LocalDate.of(2026, 12, 19));
        assertThat(back.bond().servedUntil()).isEqualTo(LocalDate.of(2030, 12, 19));
        assertThat(leave.getResumptionDate()).isEqualTo(LocalDate.of(2026, 12, 19));
        assertThat(leave.getResumptionStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    void sabbaticalHasNoBondToRecord() {
        stub(app(SabbaticalKind.SABBATICAL, SabbaticalStatus.APPROVED, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 12, 18)));
        MockMultipartFile file = new MockMultipartFile("file", "bond.pdf", "application/pdf", new byte[]{1});
        assertThatThrownBy(() -> service.recordBond(40L, TODAY, file, hr)).hasMessageContaining("study fellowship");
    }

    // ---- progress reports ----

    @Test
    void studyReportsAreDueEachSemesterAndASabbaticalReportAfterItEnds() {
        SabbaticalApplication study = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31));
        assertThat(SabbaticalService.reportDueDates(study))
                .containsExactly(LocalDate.of(2026, 7, 1), LocalDate.of(2027, 1, 1), LocalDate.of(2027, 7, 1));

        SabbaticalApplication sabbatical = app(SabbaticalKind.SABBATICAL, SabbaticalStatus.APPROVED, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 12, 31));
        assertThat(SabbaticalService.reportDueDates(sabbatical)).containsExactly(LocalDate.of(2027, 1, 30));
    }

    @Test
    void overdueReportsShowForTheStaffMemberAndForHr() {
        SabbaticalApplication study = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31));
        study.setBondMonths(48);
        study.setBondSignedOn(LocalDate.of(2025, 12, 1));
        history.add(study);
        when(applications.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of(study));

        List<PendingAction> mine = service.pendingActions(adaUser, Set.of());
        assertThat(mine).extracting(PendingAction::title).containsExactly(
                "File progress report 1: University of Ghana", "File progress report 2: University of Ghana");
        assertThat(mine.get(0).overdue()).isTrue();
        assertThat(mine.get(1).overdue()).isFalse();

        when(staffProfiles.findByUser(hr)).thenReturn(Optional.empty());
        List<PendingAction> hrs = service.pendingActions(hr, Set.of("SABBATICAL_MANAGE"));
        assertThat(hrs).anySatisfy(p -> {
            assertThat(p.title()).contains("Overdue");
            assertThat(p.count()).isEqualTo(1);
        });
        assertThat(service.pendingActions(hr, Set.of())).isEmpty();
    }

    @Test
    void filingAReportClearsItsDueDate() {
        SabbaticalApplication study = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 12, 31));
        stub(study);
        MockMultipartFile host = new MockMultipartFile("hostReport", "supervisor.pdf", "application/pdf", new byte[]{1});
        when(storage.store(host, adaUser)).thenReturn(StoredDocument.builder().originalFilename("supervisor.pdf").build());

        ApplicationResponse r = service.submitReport(40L, adaUser, "Completed coursework and passed the qualifying exam.", null, host);

        assertThat(r.reports()).hasSize(1);
        assertThat(r.reports().get(0).hostReport().fileName()).isEqualTo("supervisor.pdf");
        assertThat(r.reportOverdue()).isFalse();
        assertThat(r.reportsDue()).extracting(ReportDue::periodNo).containsExactly(2, 3);
        assertThatThrownBy(() -> service.submitReport(40L, stranger, "x", null, null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void unsignedBondAndReturnsToRecordReachHr() {
        SabbaticalApplication s = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.APPROVED, LocalDate.of(2025, 1, 6), LocalDate.of(2026, 12, 1));
        s.setBondMonths(48);
        when(staffProfiles.findByUser(hr)).thenReturn(Optional.empty());
        when(applications.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of(s));

        List<String> titles = service.pendingActions(hr, Set.of("SABBATICAL_MANAGE")).stream().map(PendingAction::title).toList();

        assertThat(titles).contains("Study fellowship bonds to record", "Returns from sabbatical or study to record");
    }

    // ---- helpers ----

    private SabbaticalApplication pendingStudy() {
        SabbaticalApplication a = app(SabbaticalKind.STUDY_FELLOWSHIP, SabbaticalStatus.PENDING_HEAD, LocalDate.of(2027, 2, 1), LocalDate.of(2029, 1, 31));
        a.setProgramme("PhD Physics");
        a.setHeadApprover(head);
        a.setDeanApprover(dean);
        stub(a);
        return a;
    }

    private void stub(SabbaticalApplication a) {
        when(applications.findById(40L)).thenReturn(Optional.of(a));
    }

    private SabbaticalApplication app(SabbaticalKind kind, SabbaticalStatus status, LocalDate start, LocalDate end) {
        SabbaticalApplication a = SabbaticalApplication.builder().staffProfile(ada).kind(kind).status(status)
                .hostInstitution("University of Ghana").country("Ghana").programme(kind == SabbaticalKind.STUDY_FELLOWSHIP ? "PhD" : null)
                .startDate(start).endDate(end).months(SabbaticalService.months(start, end)).workPlan("Plan").funding("TETFund").build();
        a.setId(40L);
        return a;
    }

    private static ApplicationInput input(SabbaticalKind kind, String programme, LocalDate start, LocalDate end) {
        return new ApplicationInput(kind, "University of Ghana", "Ghana", programme, start, end, "Write two papers", "TETFund");
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        return u;
    }
}
