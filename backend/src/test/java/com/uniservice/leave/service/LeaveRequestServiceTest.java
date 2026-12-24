package com.uniservice.leave.service;

import com.uniservice.auth.entity.Permission;
import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.leave.dto.*;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.service.OrgUnitService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveRequestServiceTest {

    @Mock private LeaveRequestRepository repository;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository userRepository;
    @Mock private OrgUnitService orgUnits;
    @Mock private NotificationService notifications;
    @Mock private PublicHolidayRepository holidays;

    private LeaveRequestService service;

    private User staffUser;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new LeaveRequestService(repository, staffProfiles, userRepository, orgUnits, notifications, new WorkCalendar(holidays));

        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("jdoe");
        staffUser.setFirstName("Jane");
        staffUser.setLastName("Doe");

        profile = StaffProfile.builder().user(staffUser).staffNumber("STAFF-0001").gradeLevel(10).build();
        profile.setId(5L);

        lenient().when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
    }

    private LeaveRequest request(LeaveStatus status) {
        LeaveRequest r = LeaveRequest.builder()
                .staffProfile(profile)
                .leaveType(LeaveType.ANNUAL)
                .startDate(LocalDate.now().plusDays(1))
                .endDate(LocalDate.now().plusDays(3))
                .numberOfDays(3)
                .reason("Rest")
                .status(status)
                .build();
        r.setId(9L);
        return r;
    }

    // --- getLeaveBalance ---

    @Test
    void getLeaveBalance_gradeBelow7_entitles21Days() {
        profile.setGradeLevel(5);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());

        LeaveBalanceResponse balance = service.getLeaveBalance(staffUser);

        assertThat(balance.annualEntitlementDays()).isEqualTo(21);
        assertThat(balance.remainingDaysThisYear()).isEqualTo(21);
    }

    @Test
    void getLeaveBalance_grade7to14_entitles30Days() {
        profile.setGradeLevel(10);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());

        LeaveBalanceResponse balance = service.getLeaveBalance(staffUser);

        assertThat(balance.annualEntitlementDays()).isEqualTo(30);
    }

    @Test
    void getLeaveBalance_grade15Plus_entitles42Days() {
        profile.setGradeLevel(16);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());

        LeaveBalanceResponse balance = service.getLeaveBalance(staffUser);

        assertThat(balance.annualEntitlementDays()).isEqualTo(42);
    }

    @Test
    void getLeaveBalance_subtractsOnlyApprovedRequestsThisYear() {
        profile.setGradeLevel(10);
        LeaveRequest approvedThisYear = request(LeaveStatus.APPROVED);
        LeaveRequest pending = request(LeaveStatus.PENDING);
        LeaveRequest approvedLastYear = LeaveRequest.builder()
                .staffProfile(profile).leaveType(LeaveType.ANNUAL)
                .startDate(LocalDate.now().minusYears(1)).endDate(LocalDate.now().minusYears(1).plusDays(4))
                .numberOfDays(5).reason("x").status(LeaveStatus.APPROVED).build();
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile))
                .thenReturn(List.of(approvedThisYear, pending, approvedLastYear));

        LeaveBalanceResponse balance = service.getLeaveBalance(staffUser);

        assertThat(balance.usedDaysThisYear()).isEqualTo(3);
        assertThat(balance.remainingDaysThisYear()).isEqualTo(27);
    }

    @Test
    void getLeaveBalance_studyLeaveFromASabbaticalDoesNotUseUpAnnualLeave() {
        profile.setGradeLevel(10);
        LeaveRequest study = LeaveRequest.builder()
                .staffProfile(profile).leaveType(LeaveType.STUDY)
                .startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(179))
                .numberOfDays(180).reason("Sabbatical leave").status(LeaveStatus.APPROVED).build();
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(study));

        assertThat(service.getLeaveBalance(staffUser).remainingDaysThisYear()).isEqualTo(30);
    }

    @Test
    void certifiedSickLeave_isApprovedWithANeutralReason_andDoesNotUseUpAnnualLeave() {
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        User officer = new User();
        officer.setId(3L);
        LocalDate start = LocalDate.now().withDayOfYear(1).plusDays(10);

        LeaveRequest sick = service.recordCertifiedSickLeave(profile, start, start.plusDays(4), officer);

        assertThat(sick.getLeaveType()).isEqualTo(LeaveType.SICK);
        assertThat(sick.getStatus()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(sick.getNumberOfDays()).isEqualTo(5);
        assertThat(sick.getReason()).isEqualTo(LeaveRequestService.CERTIFIED_SICK_LEAVE_REASON);
        assertThat(sick.getReviewer()).isSameAs(officer);

        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(sick));
        assertThat(service.getLeaveBalance(staffUser).usedDaysThisYear()).isZero();
    }

    // --- create ---

    @Test
    void create_endBeforeStart_throws() {
        CreateLeaveRequest input = new CreateLeaveRequest(LeaveType.ANNUAL, LocalDate.now().plusDays(5), LocalDate.now().plusDays(1), "x", null, null, null);

        assertThatThrownBy(() -> service.create(input, staffUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("End date");
    }

    @Test
    void create_startsInPast_throws() {
        CreateLeaveRequest input = new CreateLeaveRequest(LeaveType.ANNUAL, LocalDate.now().minusDays(1), LocalDate.now().plusDays(1), "x", null, null, null);

        assertThatThrownBy(() -> service.create(input, staffUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("past");
    }

    @Test
    void create_exceedsRemainingBalance_throws() {
        profile.setGradeLevel(10);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        CreateLeaveRequest input = new CreateLeaveRequest(
                LeaveType.ANNUAL, LocalDate.now().plusDays(1), LocalDate.now().plusDays(60), "x", null, null, null);

        assertThatThrownBy(() -> service.create(input, staffUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds your remaining annual leave balance");
    }

    @Test
    void create_withHandoverOfficer_setsPendingHandoverAndNotifiesThem() {
        profile.setGradeLevel(10);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        User handover = new User();
        handover.setId(2L);
        handover.setFirstName("Bob");
        when(userRepository.findById(2L)).thenReturn(Optional.of(handover));
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateLeaveRequest input = new CreateLeaveRequest(
                LeaveType.ANNUAL, LocalDate.now().plusDays(1), LocalDate.now().plusDays(3), "Rest", 2L, "cover my desk", null);

        LeaveRequestResponse result = service.create(input, staffUser);

        assertThat(result.handoverStatus()).isEqualTo("PENDING");
        verify(notifications).notify(eq(handover), contains("handover officer"), eq("/leave"));
    }

    // --- working days ---

    private LocalDate aMondayAhead() {
        return LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY)).plusWeeks(1);
    }

    private static PublicHoliday holiday(LocalDate date, HolidayType type, OrgUnit... units) {
        return PublicHoliday.builder().holidayDate(date).name("Day off " + date).type(type)
                .units(new java.util.HashSet<>(List.of(units))).build();
    }

    @Test
    void create_countsWorkingDays_skippingWeekendsAndHolidays() {
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        LocalDate monday = aMondayAhead();
        LocalDate nextMonday = monday.plusWeeks(1);
        // Monday to the following Monday: 8 calendar days, 6 weekdays, one of them (Wednesday) a public holiday.
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(monday, nextMonday))
                .thenReturn(List.of(holiday(monday.plusDays(2), HolidayType.PUBLIC_HOLIDAY)));

        LeaveRequestResponse result = service.create(
                new CreateLeaveRequest(LeaveType.ANNUAL, monday, nextMonday, "Rest", null, null, null), staffUser);

        assertThat(result.numberOfDays()).isEqualTo(8);
        assertThat(result.workingDays()).isEqualTo(5);
    }

    @Test
    void create_aClosureOnlyCountsForStaffInThatUnitOrBelow() {
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        OrgUnit faculty = OrgUnit.builder().name("Faculty of Science").build();
        faculty.setId(20L);
        OrgUnit physics = OrgUnit.builder().name("Physics").parent(faculty).build();
        physics.setId(21L);
        OrgUnit library = OrgUnit.builder().name("Library").build();
        library.setId(22L);
        profile.setOrgUnit(physics);
        LocalDate monday = aMondayAhead();
        LocalDate friday = monday.plusDays(4);
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(monday, friday)).thenReturn(List.of(
                holiday(monday, HolidayType.UNIVERSITY_CLOSURE, faculty),
                holiday(monday.plusDays(1), HolidayType.UNIVERSITY_CLOSURE, library)));

        LeaveRequestResponse result = service.create(
                new CreateLeaveRequest(LeaveType.ANNUAL, monday, friday, "Rest", null, null, null), staffUser);

        // The faculty's closure covers Physics; the library's does not.
        assertThat(result.workingDays()).isEqualTo(4);
    }

    @Test
    void create_onlyWeekendsAndHolidays_isRejected() {
        LocalDate monday = aMondayAhead();
        LocalDate saturday = monday.minusDays(2);
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(saturday, monday))
                .thenReturn(List.of(holiday(monday, HolidayType.PUBLIC_HOLIDAY)));

        assertThatThrownBy(() -> service.create(
                new CreateLeaveRequest(LeaveType.ANNUAL, saturday, monday, "Rest", null, null, null), staffUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("weekend or a public holiday");
    }

    @Test
    void getLeaveBalance_usesWorkingDaysWhenRecorded_andCalendarDaysForOlderRequests() {
        profile.setGradeLevel(10);
        LeaveRequest older = request(LeaveStatus.APPROVED); // 3 calendar days, from before working days were kept
        LeaveRequest newer = LeaveRequest.builder().staffProfile(profile).leaveType(LeaveType.ANNUAL)
                .startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(9)).numberOfDays(10).workingDays(7)
                .reason("x").status(LeaveStatus.APPROVED).build();
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(older, newer));

        LeaveBalanceResponse balance = service.getLeaveBalance(staffUser);

        assertThat(balance.usedDaysThisYear()).isEqualTo(10);
        assertThat(balance.remainingDaysThisYear()).isEqualTo(20);
    }

    @Test
    void create_withoutHandoverOfficer_handoverNotRequired() {
        profile.setGradeLevel(10);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateLeaveRequest input = new CreateLeaveRequest(
                LeaveType.ANNUAL, LocalDate.now().plusDays(1), LocalDate.now().plusDays(3), "Rest", null, null, null);

        LeaveRequestResponse result = service.create(input, staffUser);

        assertThat(result.handoverStatus()).isEqualTo("NOT_REQUIRED");
    }

    @Test
    void create_withAllowanceRequest_setsPendingPayrollAndAmount() {
        profile.setGradeLevel(10);
        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateLeaveRequest input = new CreateLeaveRequest(
                LeaveType.ANNUAL, LocalDate.now().plusDays(1), LocalDate.now().plusDays(3), "Rest", null, null, true);

        LeaveRequestResponse result = service.create(input, staffUser);

        assertThat(result.allowanceHandoffStatus()).isEqualTo("PENDING_PAYROLL");
        assertThat(result.allowanceAmount()).isEqualByComparingTo(BigDecimal.valueOf(50000.00));
    }

    @Test
    void create_notifiesApprover() {
        OrgUnit dept = OrgUnit.builder().name("CS").code("CS").type(OrgUnitType.DEPARTMENT).build();
        dept.setId(3L);
        User head = new User();
        head.setId(4L);
        dept.setHead(head);
        profile.setOrgUnit(dept);
        profile.setGradeLevel(10);

        when(repository.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(repository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateLeaveRequest input = new CreateLeaveRequest(
                LeaveType.ANNUAL, LocalDate.now().plusDays(1), LocalDate.now().plusDays(3), "Rest", null, null, null);

        service.create(input, staffUser);

        verify(notifications).notify(eq(head), contains("awaits your review"), eq("/leave/pending"));
    }

    // --- acceptHandover ---

    @Test
    void acceptHandover_byDesignatedOfficer_setsAccepted() {
        User handoverOfficer = new User();
        handoverOfficer.setId(2L);
        handoverOfficer.setFirstName("Bob");
        handoverOfficer.setLastName("Smith");
        LeaveRequest req = request(LeaveStatus.PENDING);
        req.setHandoverOfficer(handoverOfficer);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LeaveRequestResponse result = service.acceptHandover(9L, handoverOfficer);

        assertThat(result.handoverStatus()).isEqualTo("ACCEPTED");
        verify(notifications).notify(eq(staffUser), contains("accepted your leave handover"), eq("/leave"));
    }

    @Test
    void acceptHandover_byNonDesignatedUser_throws() {
        User handoverOfficer = new User();
        handoverOfficer.setId(2L);
        LeaveRequest req = request(LeaveStatus.PENDING);
        req.setHandoverOfficer(handoverOfficer);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User stranger = new User();
        stranger.setId(99L);

        assertThatThrownBy(() -> service.acceptHandover(9L, stranger))
                .isInstanceOf(AccessDeniedException.class);
    }

    // --- approve / reject ---

    @Test
    void approve_byUserWithStaffWrite_succeeds() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User hr = new User();
        hr.setId(50L);
        Permission staffWrite = Permission.builder().name("STAFF_WRITE").build();
        Role hrRole = Role.builder().name("HR_ADMIN").permissions(Set.of(staffWrite)).build();
        hr.setRoles(Set.of(hrRole));

        LeaveRequestResponse result = service.approve(9L, new ReviewLeaveRequest("Approved"), hr);

        assertThat(result.status()).isEqualTo(LeaveStatus.APPROVED);
        verify(notifications).notify(eq(staffUser), contains("approved"), eq("/leave"));
    }

    @Test
    void approve_byUnauthorizedUser_throws() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User stranger = new User();
        stranger.setId(99L);
        stranger.setRoles(Set.of());

        assertThatThrownBy(() -> service.approve(9L, new ReviewLeaveRequest("x"), stranger))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void approve_alreadyReviewedRequest_throws() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User hr = new User();
        hr.setId(50L);
        Permission staffWrite = Permission.builder().name("STAFF_WRITE").build();
        hr.setRoles(Set.of(Role.builder().name("HR_ADMIN").permissions(Set.of(staffWrite)).build()));

        assertThatThrownBy(() -> service.approve(9L, new ReviewLeaveRequest("x"), hr))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already been reviewed");
    }

    @Test
    void approve_withEligibleAllowance_marksProcessedToPayroll() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        req.setAllowanceEligible(true);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User hr = new User();
        hr.setId(50L);
        hr.setRoles(Set.of(Role.builder().name("HR_ADMIN").permissions(Set.of(Permission.builder().name("STAFF_WRITE").build())).build()));

        LeaveRequestResponse result = service.approve(9L, new ReviewLeaveRequest("x"), hr);

        assertThat(result.allowanceHandoffStatus()).isEqualTo("PROCESSED_TO_PAYROLL");
    }

    @Test
    void reject_byHeadOfDepartment_succeeds() {
        OrgUnit dept = OrgUnit.builder().name("CS").code("CS").type(OrgUnitType.DEPARTMENT).build();
        dept.setId(3L);
        User head = new User();
        head.setId(4L);
        dept.setHead(head);
        profile.setOrgUnit(dept);

        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LeaveRequestResponse result = service.reject(9L, new ReviewLeaveRequest("Not enough cover"), head);

        assertThat(result.status()).isEqualTo(LeaveStatus.REJECTED);
    }

    // --- submitResumption / confirmResumption ---

    @Test
    void submitResumption_onOwnApprovedRequest_setsPendingConfirmation() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LeaveRequestResponse result = service.submitResumption(9L, new SubmitResumptionRequest(LocalDate.now(), "back to work"), staffUser);

        assertThat(result.resumptionStatus()).isEqualTo("PENDING_CONFIRMATION");
    }

    @Test
    void submitResumption_onSomeoneElsesRequest_throws() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User stranger = new User();
        stranger.setId(99L);

        assertThatThrownBy(() -> service.submitResumption(9L, new SubmitResumptionRequest(LocalDate.now(), null), stranger))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void submitResumption_onNonApprovedRequest_throws() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        assertThatThrownBy(() -> service.submitResumption(9L, new SubmitResumptionRequest(LocalDate.now(), null), staffUser))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void confirmResumption_byAuthorizedReviewer_setsConfirmed() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User hr = new User();
        hr.setId(50L);
        hr.setRoles(Set.of(Role.builder().name("HR_ADMIN").permissions(Set.of(Permission.builder().name("STAFF_WRITE").build())).build()));

        LeaveRequestResponse result = service.confirmResumption(9L, hr);

        assertThat(result.resumptionStatus()).isEqualTo("CONFIRMED");
        verify(notifications).notify(eq(staffUser), contains("confirmed"), eq("/leave"));
    }

    @Test
    void confirmResumption_byUnauthorizedUser_throws() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User stranger = new User();
        stranger.setId(99L);
        stranger.setRoles(Set.of());

        assertThatThrownBy(() -> service.confirmResumption(9L, stranger))
                .isInstanceOf(AccessDeniedException.class);
    }

    // --- cancel ---

    @Test
    void cancel_ownPendingRequest_succeeds() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LeaveRequestResponse result = service.cancel(9L, staffUser);

        assertThat(result.status()).isEqualTo(LeaveStatus.CANCELLED);
    }

    @Test
    void cancel_someoneElsesRequest_throws() {
        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        User stranger = new User();
        stranger.setId(99L);

        assertThatThrownBy(() -> service.cancel(9L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void cancel_nonPendingRequest_throws() {
        LeaveRequest req = request(LeaveStatus.APPROVED);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        assertThatThrownBy(() -> service.cancel(9L, staffUser)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- overlaps (clash check while reviewing) ---

    @Test
    void overlaps_listsOthersInTheSameUnitAndThePeakAwayCount() {
        User head = new User();
        head.setId(50L);
        head.setRoles(Set.of());
        OrgUnit physics = OrgUnit.builder().name("Physics").code("PHY").type(OrgUnitType.DEPARTMENT).head(head).build();
        physics.setId(11L);
        OrgUnit law = OrgUnit.builder().name("Law").code("LAW").type(OrgUnitType.DEPARTMENT).build();
        law.setId(20L);
        profile.setOrgUnit(physics);

        LeaveRequest req = request(LeaveStatus.PENDING);
        when(repository.findById(9L)).thenReturn(Optional.of(req));

        StaffProfile colleague = colleague(6L, "Bola", physics);
        StaffProfile colleague2 = colleague(7L, "Chidi", physics);
        StaffProfile outsider = colleague(8L, "Eze", law);
        LeaveRequest a = LeaveRequest.builder().staffProfile(colleague).leaveType(LeaveType.SICK)
                .startDate(req.getStartDate()).endDate(req.getStartDate()).status(LeaveStatus.APPROVED).reason("x").build();
        a.setId(20L);
        LeaveRequest b = LeaveRequest.builder().staffProfile(colleague2).leaveType(LeaveType.ANNUAL)
                .startDate(req.getStartDate()).endDate(req.getEndDate()).status(LeaveStatus.PENDING).reason("x").build();
        b.setId(21L);
        LeaveRequest c = LeaveRequest.builder().staffProfile(outsider).leaveType(LeaveType.ANNUAL)
                .startDate(req.getStartDate()).endDate(req.getEndDate()).status(LeaveStatus.APPROVED).reason("x").build();
        c.setId(22L);
        when(repository.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                List.of(LeaveStatus.APPROVED, LeaveStatus.PENDING), req.getEndDate(), req.getStartDate()))
                .thenReturn(List.of(req, a, b, c));
        when(staffProfiles.findByEmploymentStatusNot(com.uniservice.staff.entity.EmploymentStatus.SEPARATED))
                .thenReturn(List.of(profile, colleague, colleague2, outsider));

        var check = service.overlaps(9L, head);

        assertThat(check.unitName()).isEqualTo("Physics");
        assertThat(check.unitHeadcount()).isEqualTo(3);
        assertThat(check.peakAway()).isEqualTo(3);
        assertThat(check.overlaps()).extracting(LeaveCalendarDtos.Overlap::staffName).containsExactly("Bola Staff", "Chidi Staff");
    }

    @Test
    void overlaps_byUnauthorizedUser_throws() {
        when(repository.findById(9L)).thenReturn(Optional.of(request(LeaveStatus.PENDING)));
        User stranger = new User();
        stranger.setId(99L);
        stranger.setRoles(Set.of());

        assertThatThrownBy(() -> service.overlaps(9L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    private static StaffProfile colleague(Long id, String first, OrgUnit unit) {
        User u = new User();
        u.setId(id + 100);
        u.setFirstName(first);
        u.setLastName("Staff");
        StaffProfile p = StaffProfile.builder().user(u).orgUnit(unit).staffNumber("S" + id).build();
        p.setId(id);
        return p;
    }
}
