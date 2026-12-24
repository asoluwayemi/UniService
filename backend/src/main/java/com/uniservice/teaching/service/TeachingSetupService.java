package com.uniservice.teaching.service;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.teaching.dto.TeachingDtos.*;
import com.uniservice.teaching.entity.*;
import com.uniservice.teaching.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * What the academic planning office sets up: sessions and semesters (one current), the load norms, and, with the
 * heads of department, each department's course catalogue.
 */
@Service
@RequiredArgsConstructor
public class TeachingSetupService {

    public static final String HEAD_REDUCTION = "HEAD_REDUCTION";
    public static final String UNDERLOAD_MARGIN = "UNDERLOAD_MARGIN";
    static final int DEFAULT_HEAD_REDUCTION = 3;
    static final int DEFAULT_UNDERLOAD_MARGIN = 3;

    static final List<String> TEMPLATE_HEADER = List.of("code", "title", "credit_units", "level", "lecture_hours",
            "tutorial_hours", "practical_hours", "expected_class_size");

    private final AcademicSessionRepository sessions;
    private final SemesterRepository semesters;
    private final TeachingCourseRepository courses;
    private final LoadNormRepository norms;
    private final TeachingAccess access;

    // ---- sessions and semesters ----

    @Transactional(readOnly = true)
    public List<SessionResponse> listSessions() {
        return sessions.findAllByOrderByStartDateDesc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SemesterResponse> listSemesters() {
        return semesters.findAllByOrderByStartDateDesc().stream().map(TeachingSetupService::toResponse).toList();
    }

    @Transactional
    public SessionResponse createSession(SessionInput in) {
        requireOrder(in.startDate(), in.endDate());
        String name = in.name().trim();
        if (sessions.existsByNameIgnoreCase(name)) throw new IllegalArgumentException("The " + name + " session already exists");
        return toResponse(sessions.save(AcademicSession.builder().name(name).startDate(in.startDate()).endDate(in.endDate()).build()));
    }

    @Transactional
    public SessionResponse updateSession(Long id, SessionInput in) {
        requireOrder(in.startDate(), in.endDate());
        AcademicSession s = session(id);
        String name = in.name().trim();
        if (!s.getName().equalsIgnoreCase(name) && sessions.existsByNameIgnoreCase(name)) {
            throw new IllegalArgumentException("The " + name + " session already exists");
        }
        for (Semester sem : semesters.findBySessionOrderByStartDateAsc(s)) requireWithin(sem.getStartDate(), sem.getEndDate(), in.startDate(), in.endDate());
        s.setName(name);
        s.setStartDate(in.startDate());
        s.setEndDate(in.endDate());
        return toResponse(s);
    }

    @Transactional
    public SemesterResponse addSemester(Long sessionId, SemesterInput in) {
        AcademicSession s = session(sessionId);
        requireOrder(in.startDate(), in.endDate());
        requireWithin(in.startDate(), in.endDate(), s.getStartDate(), s.getEndDate());
        String name = in.name().trim();
        if (semesters.existsBySessionAndNameIgnoreCase(s, name)) throw new IllegalArgumentException(s.getName() + " already has a " + name);
        for (Semester other : semesters.findBySessionOrderByStartDateAsc(s)) requireApart(in, other);
        return toResponse(semesters.save(Semester.builder().session(s).name(name).startDate(in.startDate()).endDate(in.endDate()).build()));
    }

    @Transactional
    public SemesterResponse updateSemester(Long id, SemesterInput in) {
        Semester sem = semester(id);
        requireOrder(in.startDate(), in.endDate());
        requireWithin(in.startDate(), in.endDate(), sem.getSession().getStartDate(), sem.getSession().getEndDate());
        String name = in.name().trim();
        for (Semester other : semesters.findBySessionOrderByStartDateAsc(sem.getSession())) {
            if (other.getId().equals(sem.getId())) continue;
            if (other.getName().equalsIgnoreCase(name)) throw new IllegalArgumentException(sem.getSession().getName() + " already has a " + name);
            requireApart(in, other);
        }
        sem.setName(name);
        sem.setStartDate(in.startDate());
        sem.setEndDate(in.endDate());
        return toResponse(sem);
    }

    /** Makes one semester the current one; the one that was current stops being so. */
    @Transactional
    public SemesterResponse makeCurrent(Long id) {
        Semester sem = semester(id);
        semesters.findFirstByCurrentTrue().filter(c -> !c.getId().equals(sem.getId())).ifPresent(c -> {
            c.setCurrent(false);
            semesters.saveAndFlush(c);
        });
        sem.setCurrent(true);
        return toResponse(semesters.save(sem));
    }

    /** The semester asked for, or the current one when none is named. */
    public Semester semesterOrCurrent(Long id) {
        if (id != null) return semester(id);
        return semesters.findFirstByCurrentTrue()
                .orElseThrow(() -> new NoSuchElementException("No current semester is set. The academic planning office sets it."));
    }

    public Optional<Semester> currentSemester() { return semesters.findFirstByCurrentTrue(); }

    public Semester semester(Long id) {
        return semesters.findById(id).orElseThrow(() -> new NoSuchElementException("Semester not found"));
    }

    private AcademicSession session(Long id) {
        return sessions.findById(id).orElseThrow(() -> new NoSuchElementException("Session not found"));
    }

    private static void requireOrder(java.time.LocalDate start, java.time.LocalDate end) {
        if (!end.isAfter(start)) throw new IllegalArgumentException("The end date must be after the start date");
    }

    private static void requireWithin(java.time.LocalDate start, java.time.LocalDate end, java.time.LocalDate from, java.time.LocalDate to) {
        if (start.isBefore(from) || end.isAfter(to)) throw new IllegalArgumentException("A semester must fall within its session (" + from + " to " + to + ")");
    }

    private static void requireApart(SemesterInput in, Semester other) {
        if (!in.startDate().isAfter(other.getEndDate()) && !in.endDate().isBefore(other.getStartDate())) {
            throw new IllegalArgumentException("The dates overlap the " + other.getName());
        }
    }

    // ---- catalogue ----

    @Transactional(readOnly = true)
    public List<CourseResponse> courses(Long departmentId, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireView(d, user, manager);
        return courses.findByDepartmentOrderByLevelAscCodeAsc(d).stream().map(TeachingSetupService::toResponse).toList();
    }

    @Transactional
    public CourseResponse addCourse(Long departmentId, CourseInput in, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireManage(d, user, manager);
        String code = normaliseCode(in.code());
        if (courses.findByDepartmentAndCodeIgnoreCase(d, code).isPresent()) throw new IllegalArgumentException(code + " is already in the catalogue");
        TeachingCourse c = TeachingCourse.builder().department(d).code(code).build();
        apply(c, in);
        return toResponse(courses.save(c));
    }

    @Transactional
    public CourseResponse updateCourse(Long id, CourseInput in, User user, boolean manager) {
        TeachingCourse c = courses.findById(id).orElseThrow(() -> new NoSuchElementException("Course not found"));
        access.requireManage(c.getDepartment(), user, manager);
        String code = normaliseCode(in.code());
        courses.findByDepartmentAndCodeIgnoreCase(c.getDepartment(), code)
                .filter(other -> !other.getId().equals(c.getId()))
                .ifPresent(other -> { throw new IllegalArgumentException(code + " is already in the catalogue"); });
        c.setCode(code);
        apply(c, in);
        return toResponse(c);
    }

    /**
     * Adds or updates courses from a CSV with the template's columns, matched on course code within the department.
     * Every row is checked first; when any row is wrong nothing is saved and the errors are returned by line.
     */
    @Transactional
    public ImportResult importCourses(Long departmentId, byte[] file, User user, boolean manager) {
        OrgUnit d = access.department(departmentId);
        access.requireManage(d, user, manager);
        List<List<String>> records = TeachingCsv.read(file);
        int headerLine = 0;
        while (headerLine < records.size() && blank(records.get(headerLine))) headerLine++;
        if (headerLine == records.size()) throw new IllegalArgumentException("The file is empty");
        Map<String, Integer> col = new HashMap<>();
        List<String> header = records.get(headerLine);
        for (int i = 0; i < header.size(); i++) {
            String key = headerKey(header.get(i));
            if (key != null) col.putIfAbsent(key, i);
        }
        for (String required : List.of("code", "title", "credit_units", "level")) {
            if (!col.containsKey(required)) throw new IllegalArgumentException("The header row has no \"" + required + "\" column. Start from the template.");
        }

        List<ImportError> errors = new ArrayList<>();
        Map<String, CourseInput> rows = new LinkedHashMap<>();
        for (int r = headerLine + 1; r < records.size(); r++) {
            List<String> rec = records.get(r);
            if (blank(rec)) continue;
            int line = r + 1;
            try {
                CourseInput in = new CourseInput(cell(rec, col, "code"), cell(rec, col, "title"),
                        number(rec, col, "credit_units", 0, 30, true), number(rec, col, "level", 100, 900, true),
                        number(rec, col, "lecture_hours", 0, 40, false), number(rec, col, "tutorial_hours", 0, 40, false),
                        number(rec, col, "practical_hours", 0, 40, false), number(rec, col, "expected_class_size", 0, 10000, false), true);
                if (in.code().isBlank()) throw new IllegalArgumentException("The course code is missing");
                if (in.code().length() > 20) throw new IllegalArgumentException("The course code is longer than 20 characters");
                if (in.title().isBlank()) throw new IllegalArgumentException("The title is missing");
                if (in.title().length() > 200) throw new IllegalArgumentException("The title is longer than 200 characters");
                if (in.lectureHours() + in.tutorialHours() + in.practicalHours() == 0) {
                    throw new IllegalArgumentException("Give the weekly lecture, tutorial or practical hours");
                }
                String code = normaliseCode(in.code());
                if (rows.containsKey(code)) throw new IllegalArgumentException(code + " appears more than once in the file");
                rows.put(code, in);
            } catch (IllegalArgumentException e) {
                errors.add(new ImportError(line, e.getMessage()));
            }
        }
        if (rows.isEmpty() && errors.isEmpty()) throw new IllegalArgumentException("The file has no courses under the header row");
        if (!errors.isEmpty()) return new ImportResult(0, 0, errors);

        int created = 0, updated = 0;
        for (Map.Entry<String, CourseInput> e : rows.entrySet()) {
            Optional<TeachingCourse> existing = courses.findByDepartmentAndCodeIgnoreCase(d, e.getKey());
            TeachingCourse c = existing.orElseGet(() -> TeachingCourse.builder().department(d).code(e.getKey()).build());
            c.setCode(e.getKey());
            apply(c, e.getValue());
            courses.save(c);
            if (existing.isPresent()) updated++; else created++;
        }
        return new ImportResult(created, updated, List.of());
    }

    public String courseTemplate() {
        return TeachingCsv.write(List.of(TEMPLATE_HEADER, List.of("PHY101", "General Physics I", 3, 100, 2, 1, 1, 250)));
    }

    private static void apply(TeachingCourse c, CourseInput in) {
        if (in.lectureHours() + in.tutorialHours() + in.practicalHours() == 0) {
            throw new IllegalArgumentException(c.getCode() + ": give the weekly lecture, tutorial or practical hours");
        }
        c.setTitle(in.title().trim());
        c.setCreditUnits(in.creditUnits());
        c.setLevel(in.level());
        c.setLectureHours(in.lectureHours());
        c.setTutorialHours(in.tutorialHours());
        c.setPracticalHours(in.practicalHours());
        c.setExpectedClassSize(in.expectedClassSize());
        if (in.active() != null) c.setActive(in.active());
    }

    static String normaliseCode(String code) {
        return code == null ? "" : code.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private static String headerKey(String raw) {
        String h = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return switch (h) {
            case "code", "coursecode" -> "code";
            case "title", "coursetitle" -> "title";
            case "creditunits", "credits", "units", "cu" -> "credit_units";
            case "level" -> "level";
            case "lecturehours", "lecture", "lectures", "l" -> "lecture_hours";
            case "tutorialhours", "tutorial", "tutorials", "t" -> "tutorial_hours";
            case "practicalhours", "practical", "practicals", "p" -> "practical_hours";
            case "expectedclasssize", "classsize", "students", "expectedstudents" -> "expected_class_size";
            default -> null;
        };
    }

    private static String cell(List<String> rec, Map<String, Integer> col, String key) {
        Integer i = col.get(key);
        return i == null || i >= rec.size() ? "" : rec.get(i).trim();
    }

    private static int number(List<String> rec, Map<String, Integer> col, String key, int min, int max, boolean required) {
        String v = cell(rec, col, key);
        String label = key.replace('_', ' ');
        if (v.isEmpty()) {
            if (required) throw new IllegalArgumentException("The " + label + " is missing");
            return 0;
        }
        int n;
        try {
            n = Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The " + label + " \"" + v + "\" is not a whole number");
        }
        if (n < min || n > max) throw new IllegalArgumentException("The " + label + " must be between " + min + " and " + max);
        return n;
    }

    private static boolean blank(List<String> rec) {
        return rec.stream().allMatch(s -> s == null || s.isBlank());
    }

    // ---- norms ----

    @Transactional(readOnly = true)
    public List<NormResponse> norms() {
        Map<String, Integer> saved = savedNorms();
        List<NormResponse> out = new ArrayList<>();
        for (AcademicRank r : AcademicRank.values()) out.add(new NormResponse(r.name(), r.label(), saved.getOrDefault(r.name(), r.defaultHours()), r.defaultHours()));
        out.add(new NormResponse(HEAD_REDUCTION, "Reduction for heads of department or unit", saved.getOrDefault(HEAD_REDUCTION, DEFAULT_HEAD_REDUCTION), DEFAULT_HEAD_REDUCTION));
        out.add(new NormResponse(UNDERLOAD_MARGIN, "Hours below the norm before a lecturer is flagged as underloaded", saved.getOrDefault(UNDERLOAD_MARGIN, DEFAULT_UNDERLOAD_MARGIN), DEFAULT_UNDERLOAD_MARGIN));
        return out;
    }

    @Transactional
    public List<NormResponse> updateNorms(NormsInput in) {
        Set<String> known = new HashSet<>(List.of(HEAD_REDUCTION, UNDERLOAD_MARGIN));
        for (AcademicRank r : AcademicRank.values()) known.add(r.name());
        for (Map.Entry<String, Integer> e : in.hours().entrySet()) {
            if (!known.contains(e.getKey())) throw new IllegalArgumentException("Unknown setting " + e.getKey());
            if (e.getValue() == null || e.getValue() < 0 || e.getValue() > 40) throw new IllegalArgumentException("Hours must be between 0 and 40");
            LoadNorm n = norms.findByKey(e.getKey()).orElseGet(() -> LoadNorm.builder().key(e.getKey()).build());
            n.setHours(e.getValue());
            norms.save(n);
        }
        return norms();
    }

    /** The norms in force: saved values with the defaults filling any gaps. */
    public Norms currentNorms() {
        Map<String, Integer> saved = savedNorms();
        Map<AcademicRank, Integer> byRank = new EnumMap<>(AcademicRank.class);
        for (AcademicRank r : AcademicRank.values()) byRank.put(r, saved.getOrDefault(r.name(), r.defaultHours()));
        return new Norms(byRank, saved.getOrDefault(HEAD_REDUCTION, DEFAULT_HEAD_REDUCTION), saved.getOrDefault(UNDERLOAD_MARGIN, DEFAULT_UNDERLOAD_MARGIN));
    }

    private Map<String, Integer> savedNorms() {
        Map<String, Integer> out = new HashMap<>();
        for (LoadNorm n : norms.findAll()) out.put(n.getKey(), n.getHours());
        return out;
    }

    /** Weekly contact-hour norms by rank, the head's reduction and the underload margin. */
    public record Norms(Map<AcademicRank, Integer> byRank, int headReduction, int underloadMargin) {
        public int normFor(AcademicRank rank, boolean head) {
            int base = byRank.getOrDefault(rank, rank.defaultHours());
            return Math.max(0, head ? base - headReduction : base);
        }

        /** OVER above the norm, UNDER more than the margin below it, otherwise OK. */
        public String status(double hours, int norm) {
            if (hours > norm + 1e-9) return "OVER";
            if (hours < norm - underloadMargin - 1e-9) return "UNDER";
            return "OK";
        }
    }

    // ---- mapping ----

    private SessionResponse toResponse(AcademicSession s) {
        return new SessionResponse(s.getId(), s.getName(), s.getStartDate(), s.getEndDate(),
                semesters.findBySessionOrderByStartDateAsc(s).stream().map(TeachingSetupService::toResponse).toList());
    }

    public static SemesterResponse toResponse(Semester s) {
        return new SemesterResponse(s.getId(), s.getSession().getId(), s.getSession().getName(), s.getName(), s.label(),
                s.getStartDate(), s.getEndDate(), s.isCurrent());
    }

    public static CourseResponse toResponse(TeachingCourse c) {
        return new CourseResponse(c.getId(), c.getDepartment().getId(), c.getDepartment().getName(), c.getCode(), c.getTitle(),
                c.getCreditUnits(), c.getLevel(), c.getLectureHours(), c.getTutorialHours(), c.getPracticalHours(),
                c.weeklyHours(), c.getExpectedClassSize(), c.isActive());
    }
}
