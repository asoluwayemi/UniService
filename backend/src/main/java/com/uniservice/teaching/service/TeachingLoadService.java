package com.uniservice.teaching.service;

import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.sabbatical.entity.SabbaticalApplication;
import com.uniservice.sabbatical.entity.SabbaticalStatus;
import com.uniservice.sabbatical.repository.SabbaticalApplicationRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.teaching.dto.TeachingDtos.*;
import com.uniservice.teaching.entity.*;
import com.uniservice.teaching.repository.*;
import com.uniservice.teaching.service.TeachingSetupService.Norms;
import com.uniservice.teaching.service.TimetableClashes.PlacedSlot;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * A semester's teaching: the head of department offers catalogue courses, shares each one's weekly hours between
 * lecturers of the department (one of them the coordinator) and places its weekly slots. Each lecturer's contact
 * hours are checked against the norm for their rank; staff away on approved sabbatical, study fellowship or long
 * leave during the semester are shown as unavailable and cannot be given courses.
 */
@Service
@RequiredArgsConstructor
public class TeachingLoadService {

    /** Approved leave that covers at least this many days of a semester makes a lecturer unavailable for it. */
    public static final int LONG_LEAVE_DAYS = 14;
    private static final List<EmploymentStatus> SERVING = List.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);

    private final TeachingSetupService setup;
    private final TeachingAccess access;
    private final TeachingCourseRepository courses;
    private final CourseOfferingRepository offerings;
    private final TimetableSlotRepository slots;
    private final TeachingStaffRepository teachingStaff;
    private final StaffProfileRepository staffProfiles;
    private final LeaveRequestRepository leaves;
    private final SabbaticalApplicationRepository sabbaticals;
    private final Clock clock;

    // ---- offerings ----

    @Transactional(readOnly = true)
    public List<OfferingResponse> offerings(Long departmentId, Long semesterId, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireView(d, user, manager);
        Semester sem = setup.semesterOrCurrent(semesterId);
        return offerings.findBySemesterAndDepartment(sem, d).stream().map(this::toResponse).toList();
    }

    @Transactional
    public OfferingResponse offer(Long departmentId, Long semesterId, OfferingInput in, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireManage(d, user, manager);
        Semester sem = setup.semesterOrCurrent(semesterId);
        TeachingCourse course = courses.findById(in.courseId()).orElseThrow(() -> new NoSuchElementException("Course not found"));
        if (!course.getDepartment().getId().equals(d.getId())) throw new IllegalArgumentException(course.getCode() + " is not in the " + d.getName() + " catalogue");
        if (!course.isActive()) throw new IllegalArgumentException(course.getCode() + " is no longer taught");
        if (offerings.existsBySemesterAndCourse(sem, course)) throw new IllegalArgumentException(course.getCode() + " is already offered in " + sem.label());
        CourseOffering o = CourseOffering.builder().semester(sem).course(course).build();
        assign(o, in.lecturers() == null ? List.of() : in.lecturers(), in.coordinatorId());
        return toResponse(offerings.save(o));
    }

    @Transactional
    public OfferingResponse reassign(Long offeringId, AssignmentInput in, User user, boolean manager) {
        CourseOffering o = offering(offeringId);
        access.requireManage(o.getCourse().getDepartment(), user, manager);
        assign(o, in.lecturers(), in.coordinatorId());
        return toResponse(offerings.save(o));
    }

    @Transactional
    public void withdraw(Long offeringId, User user, boolean manager) {
        CourseOffering o = offering(offeringId);
        access.requireManage(o.getCourse().getDepartment(), user, manager);
        offerings.delete(o);
    }

    /** Checks and records who teaches an offering: shares add up to 100%, everyone is in the department and available. */
    void assign(CourseOffering o, List<LecturerShareInput> input, Long coordinatorId) {
        OrgUnit d = o.getCourse().getDepartment();
        Set<Long> ids = new LinkedHashSet<>();
        int total = 0;
        for (LecturerShareInput l : input) {
            if (!ids.add(l.staffProfileId())) throw new IllegalArgumentException("A lecturer is listed twice");
            if (l.sharePercent() < 1 || l.sharePercent() > 100) throw new IllegalArgumentException("Each share must be between 1% and 100%");
            total += l.sharePercent();
        }
        if (!input.isEmpty() && total != 100) throw new IllegalArgumentException("The lecturers' shares add up to " + total + "%; they must add up to 100%");

        Set<Long> unitIds = access.unitTree(d).stream().map(OrgUnit::getId).collect(Collectors.toSet());
        Map<Long, StaffProfile> people = new LinkedHashMap<>();
        for (Long id : ids) {
            StaffProfile p = staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
            if (p.getOrgUnit() == null || !unitIds.contains(p.getOrgUnit().getId())) {
                throw new IllegalArgumentException(name(p) + " is not in " + d.getName());
            }
            if (p.getCategory() != StaffCategory.ACADEMIC) throw new IllegalArgumentException(name(p) + " is not academic staff");
            if (!SERVING.contains(p.getEmploymentStatus())) throw new IllegalArgumentException(name(p) + " is no longer in service");
            people.put(id, p);
        }
        Map<Long, List<Absence>> away = absences(o.getSemester(), people.values());
        boolean alreadyOn;
        for (StaffProfile p : people.values()) {
            List<Absence> a = away.getOrDefault(p.getId(), List.of());
            alreadyOn = o.getLecturers().stream().anyMatch(l -> l.getStaffProfile().getId().equals(p.getId()));
            if (!a.isEmpty() && !alreadyOn) {
                Absence first = a.get(0);
                throw new IllegalArgumentException(name(p) + " is unavailable in " + o.getSemester().label() + ": "
                        + first.kind().toLowerCase(Locale.ROOT) + " from " + first.startDate() + " to " + first.endDate());
            }
        }

        StaffProfile coordinator = null;
        if (input.isEmpty()) {
            if (coordinatorId != null) throw new IllegalArgumentException("Assign lecturers before choosing a coordinator");
        } else if (coordinatorId == null) {
            if (input.size() > 1) throw new IllegalArgumentException("Choose which lecturer coordinates the course");
            coordinator = people.values().iterator().next();
        } else {
            coordinator = people.get(coordinatorId);
            if (coordinator == null) throw new IllegalArgumentException("The coordinator must be one of the course's lecturers");
        }

        // Update in place so a lecturer who stays keeps their row (the table is unique on offering and lecturer).
        Map<Long, Integer> shares = new HashMap<>();
        input.forEach(l -> shares.put(l.staffProfileId(), l.sharePercent()));
        o.getLecturers().removeIf(l -> !shares.containsKey(l.getStaffProfile().getId()));
        for (OfferingLecturer l : o.getLecturers()) l.setSharePercent(shares.remove(l.getStaffProfile().getId()));
        for (Long id : ids) {
            if (!shares.containsKey(id)) continue;
            o.getLecturers().add(OfferingLecturer.builder().offering(o).staffProfile(people.get(id)).sharePercent(shares.get(id)).build());
        }
        o.setCoordinator(coordinator);
    }

    // ---- availability ----

    /**
     * Who is away for the semester, by staff profile id: approved sabbaticals and study fellowships that touch it, and
     * approved leave covering at least {@value #LONG_LEAVE_DAYS} of its days (the leave recorded for a sabbatical is
     * not counted twice).
     */
    Map<Long, List<Absence>> absences(Semester sem, Collection<StaffProfile> people) {
        Set<Long> ids = people.stream().map(StaffProfile::getId).collect(Collectors.toSet());
        Map<Long, List<Absence>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        Set<Long> sabbaticalLeave = new HashSet<>();
        for (SabbaticalApplication a : sabbaticals.findByStatusOrderByStartDateAsc(SabbaticalStatus.APPROVED)) {
            if (a.getLeaveRequest() != null) sabbaticalLeave.add(a.getLeaveRequest().getId());
            if (!ids.contains(a.getStaffProfile().getId())) continue;
            LocalDate end = a.getEndDate();
            if (a.getResumptionDate() != null && a.getResumptionDate().minusDays(1).isBefore(end)) end = a.getResumptionDate().minusDays(1);
            if (a.getStartDate().isAfter(sem.getEndDate()) || end.isBefore(sem.getStartDate())) continue;
            out.computeIfAbsent(a.getStaffProfile().getId(), k -> new ArrayList<>())
                    .add(new Absence(a.isStudy() ? "Study fellowship" : "Sabbatical", a.getStartDate(), end));
        }
        for (LeaveRequest l : leaves.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                List.of(LeaveStatus.APPROVED), sem.getEndDate(), sem.getStartDate())) {
            if (l.getStaffProfile() == null || !ids.contains(l.getStaffProfile().getId())) continue;
            if (l.getId() != null && sabbaticalLeave.contains(l.getId())) continue;
            LocalDate from = l.getStartDate().isAfter(sem.getStartDate()) ? l.getStartDate() : sem.getStartDate();
            LocalDate to = l.getEndDate().isBefore(sem.getEndDate()) ? l.getEndDate() : sem.getEndDate();
            if (ChronoUnit.DAYS.between(from, to) + 1 < LONG_LEAVE_DAYS) continue;
            String type = l.getLeaveType() == null ? "Leave" : label(l.getLeaveType().name()) + " leave";
            out.computeIfAbsent(l.getStaffProfile().getId(), k -> new ArrayList<>()).add(new Absence(type, l.getStartDate(), l.getEndDate()));
        }
        out.values().forEach(list -> list.sort(Comparator.comparing(Absence::startDate)));
        return out;
    }

    // ---- load ----

    @Transactional(readOnly = true)
    public DepartmentLoad departmentLoad(Long departmentId, Long semesterId, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireView(d, user, manager);
        return computeLoad(d, setup.semesterOrCurrent(semesterId), setup.currentNorms(), access.headUserIds());
    }

    DepartmentLoad computeLoad(OrgUnit d, Semester sem, Norms norms, Set<Long> heads) {
        List<StaffProfile> people = new ArrayList<>(teachingStaff.findByOrgUnitInAndCategoryAndEmploymentStatusIn(
                access.unitTree(d), StaffCategory.ACADEMIC, SERVING));
        List<CourseOffering> offered = offerings.findBySemesterAndDepartment(sem, d);
        Map<Long, Double> hours = new HashMap<>();
        Map<Long, List<String>> taught = new HashMap<>();
        Set<Long> known = people.stream().map(StaffProfile::getId).collect(Collectors.toCollection(HashSet::new));
        for (CourseOffering o : offered) {
            for (OfferingLecturer l : o.getLecturers()) {
                StaffProfile p = l.getStaffProfile();
                if (known.add(p.getId())) people.add(p); // moved out of the department after being assigned
                hours.merge(p.getId(), hoursOf(o.getCourse(), l.getSharePercent()), Double::sum);
                taught.computeIfAbsent(p.getId(), k -> new ArrayList<>()).add(o.getCourse().getCode());
            }
        }
        Map<Long, List<Absence>> away = absences(sem, people);
        List<LecturerLoad> rows = new ArrayList<>();
        for (StaffProfile p : people) {
            AcademicRank rank = AcademicRank.fromDesignation(p.getDesignation());
            boolean head = p.getUser() != null && heads.contains(p.getUser().getId());
            int norm = norms.normFor(rank, head);
            double h = round(hours.getOrDefault(p.getId(), 0.0));
            List<Absence> a = away.getOrDefault(p.getId(), List.of());
            boolean available = a.isEmpty();
            String status = !available && h == 0 ? "UNAVAILABLE" : norms.status(h, norm);
            rows.add(new LecturerLoad(p.getId(), name(p), p.getStaffNumber(), rank.name(), rank.label(), head, norm, h, status,
                    taught.getOrDefault(p.getId(), List.of()), available, a));
        }
        rows.sort(Comparator.comparing(LecturerLoad::name, String.CASE_INSENSITIVE_ORDER));
        double total = round(rows.stream().mapToDouble(LecturerLoad::hours).sum());
        int totalNorm = rows.stream().filter(LecturerLoad::available).mapToInt(LecturerLoad::norm).sum();
        int over = (int) rows.stream().filter(r -> "OVER".equals(r.status())).count();
        int under = (int) rows.stream().filter(r -> "UNDER".equals(r.status())).count();
        int unassigned = (int) offered.stream().filter(o -> o.getLecturers().isEmpty()).count();
        return new DepartmentLoad(d.getId(), d.getName(), access.facultyOf(d).map(OrgUnit::getName).orElse(null),
                TeachingSetupService.toResponse(sem), rows, offered.size(), unassigned, total, totalNorm, over, under);
    }

    /** The load of every department the person may see: all of them for the planning office, their faculty for a dean. */
    @Transactional(readOnly = true)
    public RollUp rollUp(Long semesterId, Long facultyId, User user, boolean manager) {
        Semester sem = setup.semesterOrCurrent(semesterId);
        List<OrgUnit> departments = access.activeDepartments().stream()
                .filter(d -> manager || ledBy(d, user))
                .filter(d -> facultyId == null || access.facultyOf(d).map(f -> f.getId().equals(facultyId)).orElse(false))
                .toList();
        if (!manager && departments.isEmpty()) throw new AccessDeniedException("Only deans and the academic planning office can see the roll-up");
        Norms norms = setup.currentNorms();
        Set<Long> heads = access.headUserIds();
        List<RollUpRow> rows = new ArrayList<>();
        for (OrgUnit d : departments) {
            DepartmentLoad l = computeLoad(d, sem, norms, heads);
            Optional<OrgUnit> f = access.facultyOf(d);
            rows.add(new RollUpRow(d.getId(), d.getName(), f.map(OrgUnit::getId).orElse(null), f.map(OrgUnit::getName).orElse(null),
                    l.lecturers().size(), (int) l.lecturers().stream().filter(x -> !x.available()).count(), l.offerings(),
                    l.unassignedOfferings(), l.totalHours(), l.totalNorm(), l.overloaded(), l.underloaded()));
        }
        rows.sort(Comparator.comparing((RollUpRow r) -> r.facultyName() == null ? "~" : r.facultyName(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(RollUpRow::departmentName, String.CASE_INSENSITIVE_ORDER));
        return new RollUp(TeachingSetupService.toResponse(sem), rows);
    }

    /** A dean (or anyone heading a unit above the department, other than the head of department) leads it. */
    private boolean ledBy(OrgUnit d, User user) {
        for (OrgUnit u = d.getParent(); u != null; u = u.getParent()) if (access.isHeadOf(u, user)) return true;
        return false;
    }

    @Transactional(readOnly = true)
    public String departmentLoadCsv(Long departmentId, Long semesterId, User user, boolean manager) {
        DepartmentLoad l = departmentLoad(departmentId, semesterId, user, manager);
        List<List<?>> rows = new ArrayList<>();
        rows.add(List.of("Staff number", "Name", "Rank", "Head", "Norm (h/week)", "Hours (h/week)", "Status", "Courses", "Away"));
        for (LecturerLoad r : l.lecturers()) {
            rows.add(List.of(r.staffNumber(), r.name(), r.rankLabel(), r.head() ? "Yes" : "No", r.norm(), r.hours(), r.status(),
                    String.join(" ", r.courses()), r.absences().stream().map(a -> a.kind() + " " + a.startDate() + " to " + a.endDate()).collect(Collectors.joining("; "))));
        }
        return TeachingCsv.write(rows);
    }

    @Transactional(readOnly = true)
    public String rollUpCsv(Long semesterId, Long facultyId, User user, boolean manager) {
        RollUp r = rollUp(semesterId, facultyId, user, manager);
        List<List<?>> rows = new ArrayList<>();
        rows.add(List.of("Faculty", "Department", "Academic staff", "Unavailable", "Courses offered", "Courses without a lecturer",
                "Contact hours (h/week)", "Norm hours (h/week)", "Overloaded", "Underloaded"));
        for (RollUpRow x : r.rows()) {
            rows.add(Arrays.asList(x.facultyName(), x.departmentName(), x.staff(), x.unavailable(), x.offerings(), x.unassignedOfferings(),
                    x.totalHours(), x.totalNorm(), x.overloaded(), x.underloaded()));
        }
        return TeachingCsv.write(rows);
    }

    // ---- timetable ----

    @Transactional(readOnly = true)
    public TimetableResponse timetable(Long departmentId, Long semesterId, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireView(d, user, manager);
        Semester sem = setup.semesterOrCurrent(semesterId);
        List<PlacedSlot> all = placed(sem);
        Set<Long> mine = offerings.findBySemesterAndDepartment(sem, d).stream().map(CourseOffering::getId).collect(Collectors.toSet());
        List<SlotResponse> own = all.stream().map(PlacedSlot::slot).filter(s -> mine.contains(s.offeringId())).sorted(SLOT_ORDER).toList();
        return new TimetableResponse(own, TimetableClashes.find(all, p -> mine.contains(p.slot().offeringId())));
    }

    /** Places a weekly slot and returns any clash it makes; clashes are warnings, the slot is kept. */
    @Transactional
    public SlotResult addSlot(Long offeringId, SlotInput in, User user, boolean manager) {
        CourseOffering o = offering(offeringId);
        access.requireManage(o.getCourse().getDepartment(), user, manager);
        if (!in.endTime().isAfter(in.startTime())) throw new IllegalArgumentException("The end time must be after the start time");
        if (Duration.between(in.startTime(), in.endTime()).toHours() > 6) throw new IllegalArgumentException("A class cannot last more than 6 hours");
        TimetableSlot s = slots.save(TimetableSlot.builder().offering(o).kind(in.kind()).dayOfWeek(in.dayOfWeek())
                .startTime(in.startTime()).endTime(in.endTime()).venue(in.venue().trim().replaceAll("\\s+", " ")).build());
        if (!o.getSlots().contains(s)) o.getSlots().add(s);
        Long id = s.getId();
        List<Clash> clashes = TimetableClashes.find(placed(o.getSemester()), p -> Objects.equals(p.slot().id(), id));
        return new SlotResult(toResponse(o), clashes);
    }

    @Transactional
    public OfferingResponse removeSlot(Long slotId, User user, boolean manager) {
        TimetableSlot s = slots.findById(slotId).orElseThrow(() -> new NoSuchElementException("Slot not found"));
        CourseOffering o = s.getOffering();
        access.requireManage(o.getCourse().getDepartment(), user, manager);
        o.getSlots().remove(s);
        slots.delete(s);
        return toResponse(o);
    }

    private List<PlacedSlot> placed(Semester sem) {
        List<PlacedSlot> out = new ArrayList<>();
        for (CourseOffering o : offerings.findBySemester(sem)) {
            Map<Long, String> lecturers = new LinkedHashMap<>();
            o.getLecturers().forEach(l -> lecturers.put(l.getStaffProfile().getId(), name(l.getStaffProfile())));
            for (TimetableSlot s : o.getSlots()) out.add(new PlacedSlot(toResponse(s, o), lecturers));
        }
        return out;
    }

    private static final Comparator<SlotResponse> SLOT_ORDER = Comparator.comparing(SlotResponse::dayOfWeek)
            .thenComparing(SlotResponse::startTime).thenComparing(SlotResponse::courseCode);

    // ---- my teaching ----

    @Transactional(readOnly = true)
    public MyTeaching mine(User user, Long semesterId) {
        StaffProfile me = staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
        AcademicRank rank = AcademicRank.fromDesignation(me.getDesignation());
        Norms norms = setup.currentNorms();
        int norm = norms.normFor(rank, access.headsAnyUnit(user));
        Optional<Semester> sem = semesterId != null ? Optional.of(setup.semester(semesterId)) : setup.currentSemester();
        if (sem.isEmpty()) return new MyTeaching(null, List.of(), 0, norm, norms.status(0, norm), rank.label(), List.of(), List.of());

        List<CourseOffering> mineOffered = offerings.findBySemesterAndLecturer(sem.get(), me);
        List<MyCourse> list = new ArrayList<>();
        double total = 0;
        for (CourseOffering o : mineOffered) {
            OfferingLecturer own = o.getLecturers().stream().filter(l -> l.getStaffProfile().getId().equals(me.getId())).findFirst().orElseThrow();
            double h = hoursOf(o.getCourse(), own.getSharePercent());
            total += h;
            list.add(new MyCourse(o.getId(), o.getCourse().getCode(), o.getCourse().getTitle(), o.getCourse().getDepartment().getName(),
                    own.getSharePercent(), round(h), o.getCoordinator() != null && o.getCoordinator().getId().equals(me.getId()),
                    o.getCoordinator() == null ? null : name(o.getCoordinator()),
                    o.getLecturers().stream().filter(l -> !l.getStaffProfile().getId().equals(me.getId())).map(l -> name(l.getStaffProfile())).toList()));
        }
        Set<Long> ids = mineOffered.stream().map(CourseOffering::getId).collect(Collectors.toSet());
        List<PlacedSlot> all = placed(sem.get());
        List<SlotResponse> timetable = all.stream().map(PlacedSlot::slot).filter(s -> ids.contains(s.offeringId())).sorted(SLOT_ORDER).toList();
        List<Clash> clashes = TimetableClashes.find(all, p -> ids.contains(p.slot().offeringId())).stream()
                .filter(c -> "VENUE".equals(c.kind()) || (ids.contains(c.first().offeringId()) && ids.contains(c.second().offeringId())))
                .toList();
        double h = round(total);
        return new MyTeaching(TeachingSetupService.toResponse(sem.get()), list, h, norm, norms.status(h, norm), rank.label(), timetable, clashes);
    }

    @Transactional(readOnly = true)
    public String myCalendar(User user, Long semesterId) {
        MyTeaching t = mine(user, semesterId);
        if (t.semester() == null) throw new NoSuchElementException("No current semester is set");
        return IcsCalendar.write("Teaching " + t.semester().label(), t.semester().startDate(), t.semester().endDate(), t.timetable(), clock.instant());
    }

    // ---- helpers ----

    static double hoursOf(TeachingCourse c, int sharePercent) {
        return c.weeklyHours() * sharePercent / 100.0;
    }

    static double round(double v) { return Math.round(v * 10) / 10.0; }

    private CourseOffering offering(Long id) {
        return offerings.findById(id).orElseThrow(() -> new NoSuchElementException("Course offering not found"));
    }

    private OfferingResponse toResponse(CourseOffering o) {
        List<LecturerShare> lecturers = o.getLecturers().stream()
                .map(l -> new LecturerShare(l.getStaffProfile().getId(), name(l.getStaffProfile()), l.getSharePercent(),
                        round(hoursOf(o.getCourse(), l.getSharePercent()))))
                .toList();
        List<SlotResponse> s = o.getSlots().stream().map(x -> toResponse(x, o)).sorted(SLOT_ORDER).toList();
        double scheduled = o.getSlots().stream().mapToLong(x -> Duration.between(x.getStartTime(), x.getEndTime()).toMinutes()).sum() / 60.0;
        return new OfferingResponse(o.getId(), o.getSemester().getId(), TeachingSetupService.toResponse(o.getCourse()), lecturers,
                o.getCoordinator() == null ? null : o.getCoordinator().getId(),
                o.getCoordinator() == null ? null : name(o.getCoordinator()), s, round(scheduled));
    }

    private static SlotResponse toResponse(TimetableSlot s, CourseOffering o) {
        return new SlotResponse(s.getId(), o.getId(), o.getCourse().getCode(), o.getCourse().getTitle(), s.getKind(), s.getDayOfWeek(),
                s.getStartTime(), s.getEndTime(), s.getVenue(), o.getLecturers().stream().map(l -> name(l.getStaffProfile())).toList());
    }

    static String name(StaffProfile p) {
        User u = p.getUser();
        if (u == null) return p.getStaffNumber();
        String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? u.getUsername() : n;
    }

    private static String label(String value) {
        String w = value.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(w.charAt(0)) + w.substring(1);
    }
}
