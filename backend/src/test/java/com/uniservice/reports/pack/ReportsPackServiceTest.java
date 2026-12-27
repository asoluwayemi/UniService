package com.uniservice.reports.pack;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.auth.entity.User;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.discipline.entity.AppealOutcome;
import com.uniservice.discipline.entity.CaseCategory;
import com.uniservice.discipline.entity.CaseOutcome;
import com.uniservice.discipline.entity.DisciplinaryCase;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.entity.PromotionApplicationStatus;
import com.uniservice.reports.pack.ReportDocument.Row;
import com.uniservice.reports.pack.ReportDocument.RowStyle;
import com.uniservice.reports.pack.ReportDocument.Section;
import com.uniservice.reports.pack.ReportsPackService.ReportTimeoutException;
import com.uniservice.reports.pack.ReportsPackService.SessionOption;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.staff.entity.*;
import com.uniservice.teaching.entity.AcademicSession;
import com.uniservice.teaching.repository.AcademicSessionRepository;
import com.uniservice.training.entity.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.SliceImpl;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportsPackServiceTest {

    @Mock private ReportsPackRepository repo;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private AcademicSessionRepository sessions;
    @Mock private BrandingService branding;

    private ReportsPackService service;
    static final LocalDate TODAY = LocalDate.of(2026, 12, 26);
    static final LocalDate AS_AT = LocalDate.of(2026, 12, 15);

    private OrgUnit science, physics, chemistry, registry;
    private final List<StaffProfile> staff = new ArrayList<>();
    private final Map<Long, List<AcademicQualification>> quals = new HashMap<>();
    private final List<Object[]> separationDates = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(ZoneId.of("Africa/Lagos")).toInstant(), ZoneId.of("Africa/Lagos"));
        service = new ReportsPackService(repo, orgUnits, sessions, branding, new ObjectMapper(), clock);
        when(branding.branding()).thenReturn(new Branding("University of Ibadan", "UI", null, "#0f766e", "Oyo Road", null, null, null));
        when(branding.logo()).thenThrow(new NoSuchElementException());

        science = unit(1, "Faculty of Science", "SCI", OrgUnitType.FACULTY, null);
        physics = unit(2, "Physics", "PHY", OrgUnitType.DEPARTMENT, science);
        chemistry = unit(3, "Chemistry", "CHM", OrgUnitType.DEPARTMENT, science);
        registry = unit(4, "Registry", "REG", OrgUnitType.UNIT, null);
        when(orgUnits.findAll()).thenReturn(List.of(science, physics, chemistry, registry));

        add(person(1, "UI/001", "Ade", "Bello", Gender.MALE, StaffCategory.ACADEMIC, "Professor", 15, physics, EmploymentType.FULL_TIME, LocalDate.of(2010, 1, 4)), "Ph.D.");
        add(person(2, "UI/002", "Bisi", "Okon", Gender.FEMALE, StaffCategory.ACADEMIC, "Senior Lecturer", 13, physics, EmploymentType.CONTRACT, LocalDate.of(2015, 3, 1)), "M.Sc.", "B.Sc.");
        add(person(3, "UI/003", "Chidi", "Eze", Gender.MALE, StaffCategory.ACADEMIC, "Lecturer I", 12, chemistry, EmploymentType.ADJUNCT, LocalDate.of(2020, 9, 1)), "B.Sc.");
        add(person(4, "UI/004", "Dupe", "Ali", Gender.FEMALE, StaffCategory.NON_ACADEMIC, "Clerical Officer", 5, registry, EmploymentType.FULL_TIME, LocalDate.of(2018, 5, 2)));
        add(person(5, "UI/005", "Emeka", "Obi", Gender.MALE, StaffCategory.NON_ACADEMIC, "Administrative Officer", 9, registry, EmploymentType.FULL_TIME, LocalDate.of(2019, 2, 1)));
        // appointed after the "as at" date
        add(person(6, "UI/006", "Funmi", "Ade", Gender.FEMALE, StaffCategory.ACADEMIC, "Lecturer II", 10, physics, EmploymentType.FULL_TIME, LocalDate.of(2026, 12, 20)));
        // left before the "as at" date
        StaffProfile gone = person(7, "UI/007", "Gbenga", "Ojo", Gender.MALE, StaffCategory.ACADEMIC, "Reader", 14, physics, EmploymentType.FULL_TIME, LocalDate.of(2005, 1, 1));
        gone.setEmploymentStatus(EmploymentStatus.SEPARATED);
        add(gone);
        separationDates.add(new Object[]{7L, LocalDate.of(2026, 11, 30)});
        // left after the "as at" date: still serving on it
        StaffProfile later = person(8, "UI/008", "Halima", "Musa", Gender.FEMALE, StaffCategory.ACADEMIC, "Lecturer II", 10, chemistry, EmploymentType.FULL_TIME, LocalDate.of(2021, 1, 1));
        later.setEmploymentStatus(EmploymentStatus.SEPARATED);
        add(later, "Master of Science");
        separationDates.add(new Object[]{8L, LocalDate.of(2026, 12, 20)});
        // separated with no separation record: not counted
        StaffProfile unknown = person(9, "UI/009", "Ike", "Nwa", Gender.MALE, StaffCategory.NON_ACADEMIC, "Driver", 4, registry, EmploymentType.FULL_TIME, LocalDate.of(2000, 1, 1));
        unknown.setEmploymentStatus(EmploymentStatus.SEPARATED);
        add(unknown);

        when(repo.separationDates(any())).thenReturn(separationDates);
        // two pages, to show the roll is read a page at a time
        when(repo.staffAppointedBy(any(), any())).thenAnswer(inv -> {
            Pageable p = inv.getArgument(1);
            List<StaffProfile> page = p.getPageNumber() == 0 ? staff.subList(0, 5) : staff.subList(5, staff.size());
            return new SliceImpl<>(page, p, p.getPageNumber() == 0);
        });
        when(repo.qualificationsOf(any())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return ids.stream().flatMap(id -> quals.getOrDefault(id, List.of()).stream()).toList();
        });
    }

    private static OrgUnit unit(long id, String name, String code, OrgUnitType type, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code(code).type(type).parent(parent).build();
        u.setId(id);
        return u;
    }

    private static StaffProfile person(long id, String no, String first, String last, Gender g, StaffCategory cat, String designation,
                                       Integer gl, OrgUnit unit, EmploymentType type, LocalDate hired) {
        User u = new User();
        u.setFirstName(first);
        u.setLastName(last);
        StaffProfile p = StaffProfile.builder().user(u).staffNumber(no).gender(g).category(cat).designation(designation)
                .gradeLevel(gl).gradeStep(2).orgUnit(unit).employmentType(type).dateOfHire(hired)
                .dateOfBirth(LocalDate.of(1980, 1, 1)).build();
        p.setId(id);
        return p;
    }

    private void add(StaffProfile p, String... degrees) {
        staff.add(p);
        List<AcademicQualification> list = new ArrayList<>();
        int year = 2000;
        for (String d : degrees) list.add(AcademicQualification.builder().staffProfile(p).degree(d).institution("UI").yearObtained(year++).build());
        quals.put(p.getId(), list);
    }

    private static List<String> col(Section s, int index) {
        return s.dataRows().stream().map(r -> r.cells().get(index)).toList();
    }

    private static List<String> rowFor(Section s, String first) {
        return s.rows().stream().filter(r -> r.cells().get(0).equals(first)).findFirst().map(Row::cells).orElseThrow();
    }

    private static List<String> rowFor(Section s, String first, String second) {
        return s.rows().stream().filter(r -> r.cells().size() > 1 && r.cells().get(0).equals(first) && r.cells().get(1).equals(second))
                .findFirst().map(Row::cells).orElseThrow();
    }

    // ---- nominal roll ----

    @Test
    void theNominalRollListsServingStaffGroupedByFacultyAndDepartmentWithTotals() {
        ReportDocument doc = service.build(ReportKind.NOMINAL_ROLL, AS_AT, "2026/2027", "Hauwa Bello (hbello)");

        Section roll = doc.section("Nominal roll");
        assertThat(col(roll, 1)).containsExactly("UI/003", "UI/008", "UI/001", "UI/002", "UI/005", "UI/004");
        assertThat(col(roll, 0)).containsExactly("1", "2", "3", "4", "5", "6");
        List<String> groups = roll.rows().stream().filter(r -> r.style() == RowStyle.GROUP).map(r -> r.cells().get(0)).toList();
        assertThat(groups).containsExactly("Faculty of Science / Chemistry", "Faculty of Science / Physics", "Non-faculty units / Registry");
        List<String> subtotals = roll.rows().stream().filter(r -> r.style() == RowStyle.SUBTOTAL).map(r -> r.cells().get(2)).toList();
        assertThat(subtotals).containsExactly("Total for Chemistry: 2", "Total for Physics: 2", "Total for Faculty of Science: 4",
                "Total for Registry: 2", "Total for Non-faculty units: 2");
        assertThat(roll.totalRow().cells().get(2)).isEqualTo("Total serving staff: 6");

        List<String> prof = roll.dataRows().get(2).cells();
        assertThat(prof).containsExactly("3", "UI/001", "Bello, Ade", "Male", "1980-01-01", "Physics", "Professor", "Academic",
                "15", "2", "2010-01-04", "", "Ph.D., 2000", "Active");
        assertThat(roll.dataRows().get(3).cells().get(12)).isEqualTo("M.Sc., 2000"); // masters beats the later first degree
        assertThat(roll.dataRows().get(1).cells().get(13)).isEqualTo("Serving (left 20 Dec 2026)");
        assertThat(roll.dataRows().get(4).cells().get(7)).isEqualTo("Senior non-teaching");
        assertThat(roll.dataRows().get(5).cells().get(7)).isEqualTo("Junior");

        Section totals = doc.section("Totals by faculty and department");
        assertThat(rowFor(totals, "Faculty of Science", "Physics")).containsExactly("Faculty of Science", "Physics", "2", "0", "0", "2");
        assertThat(rowFor(totals, "Non-faculty units", "Registry")).containsExactly("Non-faculty units", "Registry", "0", "1", "1", "2");
        assertThat(totals.totalRow().cells()).containsExactly("Grand total", "", "4", "1", "1", "6");

        assertThat(doc.institution()).isEqualTo("University of Ibadan");
        assertThat(doc.generatedBy()).isEqualTo("Hauwa Bello (hbello)");
        verify(repo, times(2)).staffAppointedBy(eq(AS_AT), any());
    }

    @Test
    void theAsAtDateDecidesWhoWasServing() {
        ReportDocument doc = service.build(ReportKind.NOMINAL_ROLL, LocalDate.of(2026, 11, 30), "2026/2027", null);

        // Gbenga Ojo's last working day was 30 November, so he still counts on that day.
        assertThat(col(doc.section("Nominal roll"), 1)).contains("UI/007").doesNotContain("UI/006", "UI/009");
        assertThat(doc.section("Nominal roll").totalRow().cells().get(2)).isEqualTo("Total serving staff: 7");
        verify(repo, atLeastOnce()).staffAppointedBy(eq(LocalDate.of(2026, 11, 30)), any());
    }

    @Test
    void aFutureAsAtDateIsRefused() {
        assertThatThrownBy(() -> service.build(ReportKind.NOMINAL_ROLL, TODAY.plusDays(1), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- staff strength ----

    @Test
    void staffStrengthCountsByUnitAndCategoryRankGenderAndGradeLevel() {
        ReportDocument doc = service.build(ReportKind.STAFF_STRENGTH, AS_AT, null, null);

        Section unit = doc.section("By faculty / department and category");
        assertThat(rowFor(unit, "Faculty of Science", "Chemistry")).containsExactly("Faculty of Science", "Chemistry", "2", "0", "0", "2");
        assertThat(rowFor(unit, "Total: Faculty of Science")).containsExactly("Total: Faculty of Science", "", "4", "0", "0", "4");
        assertThat(unit.totalRow().cells()).containsExactly("Grand total", "", "4", "1", "1", "6");

        Section rank = doc.section("Academic staff by rank");
        assertThat(rowFor(rank, "Professor")).containsExactly("Professor", "1", "0", "0", "1");
        assertThat(rowFor(rank, "Senior Lecturer")).containsExactly("Senior Lecturer", "0", "1", "0", "1");
        assertThat(rowFor(rank, "Lecturer II")).containsExactly("Lecturer II", "0", "1", "0", "1");
        assertThat(rowFor(rank, "Reader")).containsExactly("Reader", "0", "0", "0", "0");
        assertThat(rank.totalRow().cells()).containsExactly("Total", "2", "2", "0", "4");

        Section gender = doc.section("By gender");
        assertThat(rowFor(gender, "Male")).containsExactly("Male", "2", "1", "0", "3");
        assertThat(rowFor(gender, "Female")).containsExactly("Female", "2", "0", "1", "3");
        assertThat(gender.totalRow().cells()).containsExactly("Total", "4", "1", "1", "6");

        Section grade = doc.section("By grade level");
        assertThat(col(grade, 0)).containsExactly("GL 05", "GL 09", "GL 10", "GL 12", "GL 13", "GL 15");
        assertThat(grade.totalRow().cells()).containsExactly("Total", "4", "1", "1", "6");
    }

    // ---- NUC return ----

    @Test
    void theNucReturnCountsAcademicStaffByDepartmentRankQualificationAndMode() {
        ReportDocument doc = service.build(ReportKind.NUC_ACADEMIC_RETURN, AS_AT, null, null);

        Section dept = doc.section("Academic staff by department and rank");
        assertThat(dept.columns()).startsWith("Faculty / college", "Department / unit", "Prof.", "Reader", "SL", "L I", "L II", "AL", "GA", "Other", "Total");
        // Prof, Reader, SL, LI, LII, AL, GA, Other, Total, PhD, Masters, Other qual, FT, Contract, PT
        assertThat(rowFor(dept, "Faculty of Science", "Physics")).containsExactly("Faculty of Science", "Physics",
                "1", "0", "1", "0", "0", "0", "0", "0", "2", "1", "1", "0", "1", "1", "0");
        assertThat(rowFor(dept, "Faculty of Science", "Chemistry")).containsExactly("Faculty of Science", "Chemistry",
                "0", "0", "0", "1", "1", "0", "0", "0", "2", "0", "1", "1", "1", "0", "1");
        assertThat(dept.rows().stream().noneMatch(r -> r.cells().contains("Registry"))).isTrue();
        assertThat(dept.totalRow().cells()).containsExactly("Grand total", "",
                "1", "0", "1", "1", "1", "0", "0", "0", "4", "1", "2", "1", "2", "1", "1");

        Section rank = doc.section("Academic staff by rank, qualification and mode of employment");
        // PhD, Masters, Other, Not recorded, Total, FT, Contract, PT
        assertThat(rowFor(rank, "Lecturer I")).containsExactly("Lecturer I", "0", "0", "1", "0", "1", "0", "0", "1");
        assertThat(rank.totalRow().cells()).containsExactly("Total", "1", "2", "1", "0", "4", "2", "1", "1");
    }

    // ---- movements ----

    @Test
    void movementsListEachKindInThePeriodWithASummary() {
        StaffProfile ade = staff.get(0);
        StaffProfile funmi = staff.get(5);
        when(repo.appointedBetween(LocalDate.of(2026, 10, 1), AS_AT)).thenReturn(List.of(staff.get(4)));
        PromotionApplication promo = PromotionApplication.builder().staffProfile(staff.get(1)).currentGradeLevel(12).requestedGradeLevel(13)
                .status(PromotionApplicationStatus.APPROVED).reviewedAt(Instant.parse("2026-11-03T09:00:00Z")).build();
        when(repo.promotionsBetween(eq(ReportsPackService.PROMOTED), any(), any())).thenReturn(List.of(promo));
        ProfileChangeRequest move = ProfileChangeRequest.builder().staffProfile(staff.get(2)).changeType(ChangeType.ORG_UNIT)
                .status(ChangeStatus.APPROVED).previousValues("{\"orgUnitCode\":\"PHY\"}").requestedValues("{\"orgUnitCode\":\"CHM\"}")
                .reviewedAt(Instant.parse("2026-10-20T09:00:00Z")).reason("x").build();
        when(repo.changesBetween(eq(ChangeType.ORG_UNIT), eq(ChangeStatus.APPROVED), any(), any())).thenReturn(List.of(move));
        when(repo.separationsBetween(ReportsPackService.EFFECTIVE, LocalDate.of(2026, 10, 1), AS_AT)).thenReturn(List.of(
                SeparationRequest.builder().staffProfile(staff.get(6)).separationType(SeparationType.RETIREMENT)
                        .status(SeparationStatus.COMPLETED).lastWorkingDay(LocalDate.of(2026, 11, 30)).build(),
                SeparationRequest.builder().staffProfile(staff.get(8)).separationType(SeparationType.DECEASED)
                        .status(SeparationStatus.APPROVED).lastWorkingDay(LocalDate.of(2026, 10, 12)).build()));
        DisciplinaryCase dismissed = DisciplinaryCase.builder().staffProfile(ade).category(CaseCategory.values()[0]).outcome(CaseOutcome.DISMISSAL)
                .decidedAt(Instant.parse("2026-12-01T12:00:00Z")).appealOutcome(AppealOutcome.UPHELD).build();
        DisciplinaryCase overturned = DisciplinaryCase.builder().staffProfile(funmi).category(CaseCategory.values()[0]).outcome(CaseOutcome.DISMISSAL)
                .decidedAt(Instant.parse("2026-12-02T12:00:00Z")).appealOutcome(AppealOutcome.OVERTURNED).build();
        when(repo.outcomesBetween(eq(CaseOutcome.DISMISSAL), any(), any())).thenReturn(List.of(dismissed, overturned));

        ReportDocument doc = service.build(ReportKind.MOVEMENTS, AS_AT, "2026/2027", null);

        assertThat(doc.period().from()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(doc.period().to()).isEqualTo(AS_AT);
        Section summary = doc.section("Summary");
        assertThat(rowFor(summary, "Appointments")).containsExactly("Appointments", "0", "1", "0", "1");
        assertThat(rowFor(summary, "Promotions")).containsExactly("Promotions", "1", "0", "0", "1");
        assertThat(rowFor(summary, "Retirements")).containsExactly("Retirements", "1", "0", "0", "1");
        assertThat(rowFor(summary, "Deaths")).containsExactly("Deaths", "0", "0", "1", "1");
        assertThat(rowFor(summary, "Dismissals")).containsExactly("Dismissals", "1", "0", "0", "1");
        assertThat(rowFor(summary, "Resignations")).containsExactly("Resignations", "0", "0", "0", "0");
        assertThat(summary.totalRow().cells()).containsExactly("Total", "4", "1", "1", "6");

        assertThat(doc.section("Promotions").dataRows().get(0).cells()).containsExactly("1", "UI/002", "Okon, Bisi",
                "Faculty of Science / Physics", "Senior Lecturer", "Academic", "GL 12 to GL 13", "2026-11-03");
        assertThat(doc.section("Transfers").dataRows().get(0).cells().get(6)).isEqualTo("From Physics to Chemistry");
        assertThat(doc.section("Dismissals").dataRows()).hasSize(1);
        assertThat(doc.section("Dismissals").dataRows().get(0).cells().get(6)).endsWith("(upheld on appeal)");
        assertThat(doc.section("Resignations").dataRows()).isEmpty();
        assertThat(doc.section("Resignations").totalRow().cells().get(2)).isEqualTo("Total: 0");
        // the period is cut off at the "as at" date
        verify(repo).separationsBetween(ReportsPackService.EFFECTIVE, LocalDate.of(2026, 10, 1), AS_AT);
    }

    @Test
    void aSessionThatStartsAfterTheAsAtDateIsRefusedForPeriodReports() {
        assertThatThrownBy(() -> service.build(ReportKind.MOVEMENTS, AS_AT, "2027/2028", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2027/2028");
    }

    // ---- leave and training ----

    @Test
    void leaveAndTrainingAreSummarisedForThePeriod() {
        LocalDate from = LocalDate.of(2026, 10, 1);
        LeaveRequest annual = LeaveRequest.builder().staffProfile(staff.get(0)).leaveType(LeaveType.ANNUAL)
                .startDate(LocalDate.of(2026, 11, 2)).endDate(LocalDate.of(2026, 11, 13)).numberOfDays(12).workingDays(10).reason("r").build();
        // 30 Sep to 9 Oct: 9 of its 10 days fall in the period
        LeaveRequest edge = LeaveRequest.builder().staffProfile(staff.get(0)).leaveType(LeaveType.ANNUAL)
                .startDate(LocalDate.of(2026, 9, 30)).endDate(LocalDate.of(2026, 10, 9)).numberOfDays(10).reason("r").build();
        LeaveRequest sick = LeaveRequest.builder().staffProfile(staff.get(3)).leaveType(LeaveType.SICK)
                .startDate(LocalDate.of(2026, 12, 1)).endDate(LocalDate.of(2026, 12, 3)).numberOfDays(3).reason("r").build();
        when(repo.leaveOverlapping(LeaveStatus.APPROVED, from, AS_AT)).thenReturn(List.of(annual, edge, sick));

        TrainingProgram workshop = TrainingProgram.builder().title("Research grant writing").trainingType(TrainingType.WORKSHOP)
                .startDate(LocalDate.of(2026, 11, 10)).endDate(LocalDate.of(2026, 11, 11)).durationHours(12).status(ProgramStatus.COMPLETED).build();
        workshop.setId(1L);
        TrainingProgram cancelled = TrainingProgram.builder().title("Called off").trainingType(TrainingType.SEMINAR)
                .startDate(LocalDate.of(2026, 11, 20)).endDate(LocalDate.of(2026, 11, 20)).durationHours(3).status(ProgramStatus.CANCELLED).build();
        cancelled.setId(2L);
        when(repo.trainingStartingBetween(from, AS_AT)).thenReturn(List.of(
                enrol(workshop, staff.get(0), EnrollmentStatus.ATTENDED),
                enrol(workshop, staff.get(4), EnrollmentStatus.ATTENDED),
                enrol(workshop, staff.get(1), EnrollmentStatus.NO_SHOW),
                enrol(workshop, staff.get(2), EnrollmentStatus.REJECTED),
                enrol(cancelled, staff.get(3), EnrollmentStatus.APPROVED)));

        ReportDocument doc = service.build(ReportKind.LEAVE_TRAINING, AS_AT, null, null);

        Section byType = doc.section("Leave taken by type");
        assertThat(rowFor(byType, "Annual")).containsExactly("Annual", "2", "1", "19");
        assertThat(rowFor(byType, "Sick")).containsExactly("Sick", "1", "1", "3");
        assertThat(byType.totalRow().cells()).containsExactly("Total", "3", "2", "22");
        Section byCat = doc.section("Leave taken by staff category");
        assertThat(rowFor(byCat, "Academic")).containsExactly("Academic", "2", "1", "19");
        assertThat(rowFor(byCat, "Junior")).containsExactly("Junior", "1", "1", "3");

        Section programmes = doc.section("Training programmes");
        assertThat(programmes.dataRows()).hasSize(1);
        assertThat(programmes.dataRows().get(0).cells()).containsExactly("Research grant writing", "Workshop", "",
                "2026-11-10", "2026-11-11", "12", "3", "2", "1", "24");
        assertThat(programmes.totalRow().cells()).containsExactly("Total: 1 programmes", "", "", "", "", "", "3", "2", "1", "24");
        assertThat(rowFor(doc.section("Training by type"), "Workshop")).containsExactly("Workshop", "1", "3", "2", "24");
        Section trainedCat = doc.section("Training attendance by staff category");
        assertThat(rowFor(trainedCat, "Academic")).containsExactly("Academic", "1", "1", "12");
        assertThat(rowFor(trainedCat, "Senior non-teaching")).containsExactly("Senior non-teaching", "1", "1", "12");
        assertThat(trainedCat.totalRow().cells()).containsExactly("Total", "2", "2", "24");
    }

    private static TrainingEnrollment enrol(TrainingProgram p, StaffProfile s, EnrollmentStatus status) {
        return TrainingEnrollment.builder().program(p).staffProfile(s).status(status).build();
    }

    // ---- sessions, time limit ----

    @Test
    void sessionsComeFromTheTeachingCalendarOrDefaultToOctoberToSeptember() {
        assertThat(service.resolveSession("2025/2026", AS_AT))
                .isEqualTo(new SessionOption("2025/2026", LocalDate.of(2025, 10, 1), LocalDate.of(2026, 9, 30)));
        assertThat(service.resolveSession(null, AS_AT).name()).isEqualTo("2026/2027");
        assertThatThrownBy(() -> service.resolveSession("2026/2028", AS_AT)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resolveSession("next year", AS_AT)).isInstanceOf(IllegalArgumentException.class);

        AcademicSession s = AcademicSession.builder().name("2026/2027").startDate(LocalDate.of(2026, 11, 2)).endDate(LocalDate.of(2027, 8, 27)).build();
        when(sessions.findAllByOrderByStartDateDesc()).thenReturn(List.of(s));
        assertThat(service.resolveSession("2026/2027", AS_AT).startDate()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(service.resolveSession(null, AS_AT).startDate()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(service.options().sessions()).extracting(SessionOption::name).containsExactly("2026/2027");
    }

    @Test
    void withoutTeachingSessionsTheOptionsOfferTheLastFiveSessionYears() {
        ReportsPackService.Options o = service.options();
        assertThat(o.sessions()).extracting(SessionOption::name).containsExactly("2026/2027", "2025/2026", "2024/2025", "2023/2024", "2022/2023");
        assertThat(o.defaultSession()).isEqualTo("2026/2027");
        assertThat(o.reports()).hasSize(5);
    }

    @Test
    void aReportThatRunsPastItsTimeLimitIsStopped() {
        service.setTimeLimitSeconds(0);
        assertThatThrownBy(() -> service.build(ReportKind.NOMINAL_ROLL, AS_AT, null, null)).isInstanceOf(ReportTimeoutException.class);
    }

    @Test
    void exportNamesTheFileAfterTheReportAndDate() {
        ReportsPackService.ReportFile csv = service.export(ReportKind.STAFF_STRENGTH, ReportFormat.CSV, AS_AT, null, "me");
        assertThat(csv.fileName()).isEqualTo("staff-strength_2026-12-15.csv");
        assertThat(csv.contentType()).startsWith("text/csv");
        ReportsPackService.ReportFile pdf = service.export(ReportKind.NOMINAL_ROLL, ReportFormat.PDF, AS_AT, null, "me");
        assertThat(pdf.fileName()).isEqualTo("nominal-roll_2026-12-15.pdf");
        assertThat(new String(pdf.bytes(), 0, 5)).isEqualTo("%PDF-");
        assertThat(pdf.rows()).isEqualTo(6 + 3);
    }
}
