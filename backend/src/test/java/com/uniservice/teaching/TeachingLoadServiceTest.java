package com.uniservice.teaching;

import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.sabbatical.entity.SabbaticalApplication;
import com.uniservice.sabbatical.entity.SabbaticalKind;
import com.uniservice.sabbatical.entity.SabbaticalStatus;
import com.uniservice.sabbatical.repository.SabbaticalApplicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.teaching.dto.TeachingDtos.*;
import com.uniservice.teaching.entity.*;
import com.uniservice.teaching.repository.*;
import com.uniservice.teaching.service.TeachingAccess;
import com.uniservice.teaching.service.TeachingLoadService;
import com.uniservice.teaching.service.TeachingSetupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TeachingLoadServiceTest {

    @Mock private AcademicSessionRepository sessions;
    @Mock private SemesterRepository semesters;
    @Mock private TeachingCourseRepository courses;
    @Mock private LoadNormRepository norms;
    @Mock private CourseOfferingRepository offerings;
    @Mock private TimetableSlotRepository slots;
    @Mock private TeachingStaffRepository teachingStaff;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private LeaveRequestRepository leaves;
    @Mock private SabbaticalApplicationRepository sabbaticals;
    @Mock private OrgUnitRepository orgUnits;

    private TeachingLoadService service;
    private User deanUser, headUser, adaUser, bayoUser, outsiderUser;
    private OrgUnit faculty, physics, chemistry;
    private StaffProfile ada, bayo, head, chem;
    private Semester first;
    private TeachingCourse phy101, phy201;
    private final List<CourseOffering> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TeachingAccess access = new TeachingAccess(orgUnits);
        TeachingSetupService setup = new TeachingSetupService(sessions, semesters, courses, norms, access);
        service = new TeachingLoadService(setup, access, courses, offerings, slots, teachingStaff, staffProfiles, leaves, sabbaticals,
                Clock.fixed(Instant.parse("2026-12-24T09:00:00Z"), ZoneOffset.UTC));

        deanUser = user(1L, "Dean", "One");
        headUser = user(2L, "Bayo", "Head");
        adaUser = user(3L, "Ada", "Obi");
        bayoUser = user(4L, "Tunde", "Ola");
        outsiderUser = user(5L, "Out", "Sider");
        faculty = unit(100L, "Faculty of Science", OrgUnitType.FACULTY, null, deanUser);
        physics = unit(101L, "Physics", OrgUnitType.DEPARTMENT, faculty, headUser);
        chemistry = unit(102L, "Chemistry", OrgUnitType.DEPARTMENT, faculty, outsiderUser);

        ada = staff(10L, adaUser, physics, "Lecturer I");
        bayo = staff(11L, bayoUser, physics, "Senior Lecturer");
        head = staff(12L, headUser, physics, "Professor");
        chem = staff(13L, outsiderUser, chemistry, "Lecturer II");

        AcademicSession session = AcademicSession.builder().name("2026/2027").startDate(LocalDate.of(2026, 10, 1)).endDate(LocalDate.of(2027, 7, 31)).build();
        session.setId(1L);
        first = Semester.builder().session(session).name("First Semester").startDate(LocalDate.of(2026, 10, 5))
                .endDate(LocalDate.of(2027, 2, 12)).current(true).build();
        first.setId(7L);
        phy101 = course(50L, "PHY101", 2, 1, 1); // 4 h/week
        phy201 = course(51L, "PHY201", 3, 0, 3); // 6 h/week

        lenient().when(orgUnits.findById(101L)).thenReturn(Optional.of(physics));
        lenient().when(orgUnits.findById(102L)).thenReturn(Optional.of(chemistry));
        lenient().when(orgUnits.findByParentAndStatus(any(), eq(OrgUnitStatus.ACTIVE))).thenReturn(List.of());
        lenient().when(orgUnits.findByStatus(OrgUnitStatus.ACTIVE)).thenReturn(List.of(faculty, physics, chemistry));
        lenient().when(semesters.findFirstByCurrentTrue()).thenReturn(Optional.of(first));
        lenient().when(semesters.findById(7L)).thenReturn(Optional.of(first));
        lenient().when(courses.findById(50L)).thenReturn(Optional.of(phy101));
        lenient().when(courses.findById(51L)).thenReturn(Optional.of(phy201));
        for (StaffProfile p : List.of(ada, bayo, head, chem)) {
            lenient().when(staffProfiles.findById(p.getId())).thenReturn(Optional.of(p));
            lenient().when(staffProfiles.findByUser(p.getUser())).thenReturn(Optional.of(p));
        }
        lenient().when(norms.findAll()).thenReturn(List.of());
        lenient().when(sabbaticals.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of());
        lenient().when(leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of());
        lenient().when(offerings.save(any())).thenAnswer(inv -> {
            CourseOffering o = inv.getArgument(0);
            if (o.getId() == null) { o.setId(900L + saved.size()); saved.add(o); }
            return o;
        });
        lenient().when(offerings.findBySemesterAndDepartment(first, physics)).thenAnswer(inv -> List.copyOf(saved));
        lenient().when(offerings.findBySemester(first)).thenAnswer(inv -> List.copyOf(saved));
        lenient().when(teachingStaff.findByOrgUnitInAndCategoryAndEmploymentStatusIn(any(), eq(StaffCategory.ACADEMIC), any()))
                .thenReturn(List.of(ada, bayo, head));
    }

    // ---- who may assign ----

    @Test
    void theHeadOfDepartmentAssignsACourseToOneLecturerWhoBecomesCoordinator() {
        OfferingResponse r = service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), headUser, false);

        assertThat(r.lecturers()).extracting(LecturerShare::name).containsExactly("Ada Obi");
        assertThat(r.lecturers().get(0).hours()).isEqualTo(4.0);
        assertThat(r.coordinatorName()).isEqualTo("Ada Obi");
    }

    @Test
    void someoneWhoIsNotTheHeadCannotAssign() {
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), adaUser, false))
                .isInstanceOf(AccessDeniedException.class);
        // The head of another department, and the dean, cannot assign Physics courses either.
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), outsiderUser, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), deanUser, false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void thePlanningOfficeMayAssignForAnyDepartment() {
        OfferingResponse r = service.offer(101L, 7L, new OfferingInput(50L, List.of(share(ada, 100)), null), outsiderUser, true);
        assertThat(r.coordinatorId()).isEqualTo(10L);
    }

    @Test
    void lecturersMustBelongToTheDepartment() {
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(share(chem, 100)), null), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is not in Physics");
    }

    @Test
    void aCourseFromAnotherDepartmentsCatalogueCannotBeOffered() {
        phy101.setDepartment(chemistry);
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(), null), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not in the Physics catalogue");
    }

    // ---- hour shares ----

    @Test
    void sharesSplitTheWeeklyHoursAndMustAddUpTo100() {
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 40)), 10L), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("add up to 90%");

        OfferingResponse r = service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 75), share(bayo, 25)), 11L), headUser, false);
        assertThat(r.lecturers()).extracting(LecturerShare::hours).containsExactly(4.5, 1.5);
        assertThat(r.coordinatorName()).isEqualTo("Tunde Ola");
    }

    @Test
    void withSeveralLecturersTheHeadMustNameACoordinatorFromAmongThem() {
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 50)), null), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("coordinates");
        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 50)), 12L), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must be one of the course's lecturers");
    }

    @Test
    void reassigningKeepsLecturersWhoStayAndDropsTheOthers() {
        OfferingResponse r = service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 50)), 10L), headUser, false);
        CourseOffering o = saved.get(0);
        OfferingLecturer adaRow = o.getLecturers().get(0);
        when(offerings.findById(r.id())).thenReturn(Optional.of(o));

        OfferingResponse after = service.reassign(r.id(), new AssignmentInput(List.of(share(ada, 100)), null), headUser, false);

        assertThat(after.lecturers()).extracting(LecturerShare::sharePercent).containsExactly(100);
        assertThat(o.getLecturers()).containsExactly(adaRow);
        assertThat(after.coordinatorId()).isEqualTo(10L);
    }

    // ---- unavailability ----

    @Test
    void staffOnApprovedSabbaticalAreUnavailableAndCannotBeGivenCourses() {
        SabbaticalApplication s = SabbaticalApplication.builder().staffProfile(bayo).kind(SabbaticalKind.SABBATICAL)
                .startDate(LocalDate.of(2026, 9, 1)).endDate(LocalDate.of(2027, 8, 31)).status(SabbaticalStatus.APPROVED).build();
        when(sabbaticals.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of(s));

        assertThatThrownBy(() -> service.offer(101L, null, new OfferingInput(50L, List.of(share(bayo, 100)), null), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Tunde Ola is unavailable").hasMessageContaining("sabbatical");

        DepartmentLoad load = service.departmentLoad(101L, null, headUser, false);
        LecturerLoad row = row(load, "Tunde Ola");
        assertThat(row.available()).isFalse();
        assertThat(row.status()).isEqualTo("UNAVAILABLE");
        assertThat(row.absences()).extracting(Absence::kind).containsExactly("Sabbatical");
    }

    @Test
    void aStudyFellowshipThatEndedWithAnEarlyResumptionBeforeTheSemesterDoesNotCount() {
        SabbaticalApplication s = SabbaticalApplication.builder().staffProfile(bayo).kind(SabbaticalKind.STUDY_FELLOWSHIP)
                .startDate(LocalDate.of(2025, 9, 1)).endDate(LocalDate.of(2026, 12, 31)).resumptionDate(LocalDate.of(2026, 9, 1))
                .status(SabbaticalStatus.APPROVED).build();
        when(sabbaticals.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of(s));

        assertThat(row(service.departmentLoad(101L, null, headUser, false), "Tunde Ola").available()).isTrue();
    }

    @Test
    void longApprovedLeaveMakesALecturerUnavailableButAShortBreakDoesNot() {
        LeaveRequest maternity = leave(ada, LeaveType.MATERNITY, LocalDate.of(2026, 11, 1), LocalDate.of(2027, 2, 28));
        LeaveRequest annual = leave(bayo, LeaveType.ANNUAL, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 31));
        when(leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(LeaveStatus.APPROVED), first.getEndDate(), first.getStartDate()))
                .thenReturn(List.of(maternity, annual));

        DepartmentLoad load = service.departmentLoad(101L, null, headUser, false);

        assertThat(row(load, "Ada Obi").available()).isFalse();
        assertThat(row(load, "Ada Obi").absences()).extracting(Absence::kind).containsExactly("Maternity leave");
        assertThat(row(load, "Tunde Ola").available()).isTrue();
    }

    @Test
    void theLeaveRecordedForASabbaticalIsNotListedTwice() {
        LeaveRequest study = leave(bayo, LeaveType.STUDY, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31));
        study.setId(77L);
        SabbaticalApplication s = SabbaticalApplication.builder().staffProfile(bayo).kind(SabbaticalKind.STUDY_FELLOWSHIP)
                .startDate(LocalDate.of(2026, 9, 1)).endDate(LocalDate.of(2027, 8, 31)).leaveRequest(study).status(SabbaticalStatus.APPROVED).build();
        when(sabbaticals.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)).thenReturn(List.of(s));
        when(leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of(study));

        assertThat(row(service.departmentLoad(101L, null, headUser, false), "Tunde Ola").absences())
                .extracting(Absence::kind).containsExactly("Study fellowship");
    }

    // ---- norms and load ----

    @Test
    void loadIsCheckedAgainstTheRankNormWithTheHeadsReduction() {
        service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 100)), null), headUser, false);   // Ada 6h
        service.offer(101L, null, new OfferingInput(50L, List.of(share(head, 100)), null), headUser, false);  // head 4h
        CourseOffering extra = CourseOffering.builder().semester(first).course(course(52L, "PHY301", 10, 0, 0)).build();
        extra.getLecturers().add(OfferingLecturer.builder().offering(extra).staffProfile(bayo).sharePercent(100).build());
        extra.setId(999L);
        saved.add(extra);                                                                                     // Bayo 10h

        DepartmentLoad load = service.departmentLoad(101L, null, headUser, false);

        LecturerLoad a = row(load, "Ada Obi");
        assertThat(a.rankLabel()).isEqualTo("Lecturer I");
        assertThat(a.norm()).isEqualTo(12);
        assertThat(a.status()).isEqualTo("UNDER"); // 6 h is more than 3 h below 12

        LecturerLoad h = row(load, "Bayo Head");
        assertThat(h.head()).isTrue();
        assertThat(h.norm()).isEqualTo(6); // professor 9 less the head's 3
        assertThat(h.hours()).isEqualTo(4.0);
        assertThat(h.status()).isEqualTo("OK");

        LecturerLoad b = row(load, "Tunde Ola");
        assertThat(b.norm()).isEqualTo(12);
        assertThat(b.status()).isEqualTo("OK"); // 10 h is within 3 h of 12

        assertThat(load.totalHours()).isEqualTo(20.0);
        assertThat(load.underloaded()).isEqualTo(1);
        assertThat(load.offerings()).isEqualTo(3);
    }

    @Test
    void savedNormsReplaceTheDefaultsAndOverloadIsFlagged() {
        when(norms.findAll()).thenReturn(List.of(LoadNorm.builder().key("LECTURER_I").hours(5).build(),
                LoadNorm.builder().key("HEAD_REDUCTION").hours(0).build()));
        service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 100)), null), headUser, false);

        DepartmentLoad load = service.departmentLoad(101L, null, headUser, false);

        assertThat(row(load, "Ada Obi").norm()).isEqualTo(5);
        assertThat(row(load, "Ada Obi").status()).isEqualTo("OVER");
        assertThat(load.overloaded()).isEqualTo(1);
        assertThat(row(load, "Bayo Head").norm()).isEqualTo(9);
    }

    @Test
    void theDeanSeesTheDepartmentAndTheFacultyRollUpButOthersDoNot() {
        service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 100)), null), headUser, false);
        when(offerings.findBySemesterAndDepartment(first, chemistry)).thenReturn(List.of());

        assertThat(service.departmentLoad(101L, null, deanUser, false).lecturers()).hasSize(3);
        assertThatThrownBy(() -> service.departmentLoad(101L, null, adaUser, false)).isInstanceOf(AccessDeniedException.class);

        RollUp r = service.rollUp(null, null, deanUser, false);
        assertThat(r.rows()).extracting(RollUpRow::departmentName).containsExactly("Chemistry", "Physics");
        RollUpRow phy = r.rows().get(1);
        assertThat(phy.facultyName()).isEqualTo("Faculty of Science");
        assertThat(phy.totalHours()).isEqualTo(6.0);
        assertThat(phy.offerings()).isEqualTo(1);

        assertThatThrownBy(() -> service.rollUp(null, null, adaUser, false)).isInstanceOf(AccessDeniedException.class);
        String csv = service.rollUpCsv(null, null, outsiderUser, true);
        assertThat(csv).startsWith("Faculty,Department,").contains("Faculty of Science,Physics,3,0,1,0,6.0,");
    }

    // ---- timetable ----

    @Test
    void placingASlotWarnsAboutLecturerAndVenueClashes() {
        service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), headUser, false);
        service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 50)), 10L), headUser, false);
        CourseOffering o101 = saved.get(0), o201 = saved.get(1);
        when(offerings.findById(o101.getId())).thenReturn(Optional.of(o101));
        when(offerings.findById(o201.getId())).thenReturn(Optional.of(o201));
        long[] ids = {500};
        when(slots.save(any())).thenAnswer(inv -> {
            TimetableSlot s = inv.getArgument(0);
            s.setId(ids[0]++);
            return s;
        });

        SlotResult firstSlot = service.addSlot(o101.getId(), slot(DayOfWeek.MONDAY, 8, 10, "LT 1"), headUser, false);
        assertThat(firstSlot.clashes()).isEmpty();

        SlotResult clash = service.addSlot(o201.getId(), slot(DayOfWeek.MONDAY, 9, 11, "lt  1"), headUser, false);
        assertThat(clash.clashes()).extracting(Clash::kind).containsExactlyInAnyOrder("VENUE", "LECTURER");
        assertThat(clash.clashes()).filteredOn(c -> c.kind().equals("LECTURER")).extracting(Clash::subject).containsExactly("Ada Obi");

        SlotResult later = service.addSlot(o201.getId(), slot(DayOfWeek.MONDAY, 10, 12, "LT 1"), headUser, false);
        assertThat(later.clashes()).as("back-to-back with PHY101, overlapping only PHY201's own 9-11 slot")
                .extracting(Clash::kind).containsExactlyInAnyOrder("VENUE", "LECTURER", "LECTURER");

        TimetableResponse t = service.timetable(101L, null, headUser, false);
        assertThat(t.slots()).hasSize(3);
        assertThat(t.clashes()).isNotEmpty();
        assertThat(o201.getSlots()).hasSize(2);
        assertThatThrownBy(() -> service.addSlot(o101.getId(), slot(DayOfWeek.MONDAY, 8, 10, "LT 2"), adaUser, false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aSlotMustEndAfterItStarts() {
        service.offer(101L, null, new OfferingInput(50L, List.of(share(ada, 100)), null), headUser, false);
        when(offerings.findById(saved.get(0).getId())).thenReturn(Optional.of(saved.get(0)));
        assertThatThrownBy(() -> service.addSlot(saved.get(0).getId(), slot(DayOfWeek.MONDAY, 10, 9, "LT 1"), headUser, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("end time");
    }

    // ---- my teaching ----

    @Test
    void myTeachingListsCoursesHoursAndExportsTheTimetableAsIcs() {
        service.offer(101L, null, new OfferingInput(51L, List.of(share(ada, 50), share(bayo, 50)), 11L), headUser, false);
        CourseOffering o = saved.get(0);
        TimetableSlot s = TimetableSlot.builder().offering(o).kind(SlotKind.LECTURE).dayOfWeek(DayOfWeek.WEDNESDAY)
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(12, 0)).venue("Physics LT, Room 2").build();
        s.setId(601L);
        o.getSlots().add(s);
        when(offerings.findBySemesterAndLecturer(first, ada)).thenReturn(List.of(o));

        MyTeaching mine = service.mine(adaUser, null);
        assertThat(mine.courses()).hasSize(1);
        MyCourse c = mine.courses().get(0);
        assertThat(c.code()).isEqualTo("PHY201");
        assertThat(c.hours()).isEqualTo(3.0);
        assertThat(c.coordinator()).isFalse();
        assertThat(c.coordinatorName()).isEqualTo("Tunde Ola");
        assertThat(c.coLecturers()).containsExactly("Tunde Ola");
        assertThat(mine.norm()).isEqualTo(12);
        assertThat(mine.status()).isEqualTo("UNDER");
        assertThat(mine.timetable()).hasSize(1);

        String ics = service.myCalendar(adaUser, null);
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("UID:teaching-slot-601@uniservice\r\n")
                .contains("DTSTART:20261007T100000\r\n")   // first Wednesday on or after 5 Oct 2026
                .contains("DTEND:20261007T120000\r\n")
                .contains("RRULE:FREQ=WEEKLY;UNTIL=20270212T235959\r\n")
                .contains("LOCATION:Physics LT\\, Room 2\r\n")
                .contains("DTSTAMP:20261224T090000Z");
    }

    @Test
    void withNoCurrentSemesterMyTeachingIsEmpty() {
        when(semesters.findFirstByCurrentTrue()).thenReturn(Optional.empty());
        when(orgUnits.findByHeadAndStatus(headUser, OrgUnitStatus.ACTIVE)).thenReturn(List.of(physics));
        MyTeaching mine = service.mine(headUser, null);
        assertThat(mine.semester()).isNull();
        assertThat(mine.norm()).isEqualTo(6); // professor and head of Physics
        assertThatThrownBy(() -> service.myCalendar(headUser, null)).isInstanceOf(NoSuchElementException.class);
    }

    // ---- helpers ----

    private static LecturerLoad row(DepartmentLoad load, String name) {
        return load.lecturers().stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    private static LecturerShareInput share(StaffProfile p, int percent) { return new LecturerShareInput(p.getId(), percent); }

    private static SlotInput slot(DayOfWeek day, int from, int to, String venue) {
        return new SlotInput(SlotKind.LECTURE, day, LocalTime.of(from, 0), LocalTime.of(to, 0), venue);
    }

    private TeachingCourse course(Long id, String code, int l, int t, int p) {
        TeachingCourse c = TeachingCourse.builder().department(physics).code(code).title(code + " title").creditUnits(3).level(100)
                .lectureHours(l).tutorialHours(t).practicalHours(p).expectedClassSize(100).build();
        c.setId(id);
        return c;
    }

    private static LeaveRequest leave(StaffProfile p, LeaveType type, LocalDate from, LocalDate to) {
        return LeaveRequest.builder().staffProfile(p).leaveType(type).startDate(from).endDate(to).status(LeaveStatus.APPROVED).reason("x").build();
    }

    private static StaffProfile staff(Long id, User u, OrgUnit unit, String designation) {
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).orgUnit(unit).designation(designation)
                .category(StaffCategory.ACADEMIC).employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }

    private static OrgUnit unit(Long id, String name, OrgUnitType type, OrgUnit parent, User head) {
        OrgUnit u = OrgUnit.builder().name(name).code(name).type(type).parent(parent).head(head).build();
        u.setId(id);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase()).firstName(first).lastName(last).build();
        u.setId(id);
        return u;
    }
}
