package com.uniservice.reports.pack;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.discipline.entity.AppealOutcome;
import com.uniservice.discipline.entity.CaseOutcome;
import com.uniservice.discipline.entity.DisciplinaryCase;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.promotion.entity.PromotionApplication;
import com.uniservice.promotion.entity.PromotionApplicationStatus;
import com.uniservice.reports.pack.ReportDocument.Period;
import com.uniservice.reports.pack.ReportDocument.Row;
import com.uniservice.reports.pack.ReportDocument.Section;
import com.uniservice.reports.pack.StaffFacts.QualBand;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.staff.entity.AcademicQualification;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.teaching.entity.AcademicRank;
import com.uniservice.teaching.entity.AcademicSession;
import com.uniservice.teaching.repository.AcademicSessionRepository;
import com.uniservice.training.entity.EnrollmentStatus;
import com.uniservice.training.entity.ProgramStatus;
import com.uniservice.training.entity.TrainingEnrollment;
import com.uniservice.training.entity.TrainingProgram;
import com.uniservice.training.entity.TrainingType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.uniservice.reports.pack.StaffFacts.*;

/**
 * Builds the audit-ready reports pack: nominal roll, staff strength, the NUC academic staff return, movements
 * during the year, and the leave and training summary, for an "as at" date and a session year.
 * Staff are read a page at a time and the persistence context is cleared between pages, so a large university's
 * roll never sits in memory as entities; each download stops once it runs past its time limit.
 */
@Service
@RequiredArgsConstructor
public class ReportsPackService {

    private static final Logger log = LoggerFactory.getLogger(ReportsPackService.class);

    static final int PAGE_SIZE = 500;
    static final List<SeparationStatus> EFFECTIVE = List.of(SeparationStatus.APPROVED, SeparationStatus.COMPLETED);
    static final List<PromotionApplicationStatus> PROMOTED = List.of(PromotionApplicationStatus.APPROVED, PromotionApplicationStatus.GAZETTED);
    static final List<AcademicRank> RANKS = List.of(AcademicRank.PROFESSOR, AcademicRank.READER, AcademicRank.SENIOR_LECTURER,
            AcademicRank.LECTURER_I, AcademicRank.LECTURER_II, AcademicRank.ASSISTANT_LECTURER, AcademicRank.GRADUATE_ASSISTANT,
            AcademicRank.OTHER);
    private static final Pattern SESSION = Pattern.compile("(\\d{4})\\s*/\\s*(\\d{4})");

    private final ReportsPackRepository repo;
    private final OrgUnitRepository orgUnits;
    private final AcademicSessionRepository sessions;
    private final BrandingService branding;
    private final ObjectMapper json;
    private final Clock clock;

    @PersistenceContext
    private EntityManager em;

    @Value("${uniservice.reports-pack.time-limit-seconds:120}")
    private long timeLimitSeconds = 120;

    void setTimeLimitSeconds(long seconds) { this.timeLimitSeconds = seconds; }

    // ---- options ----

    public record SessionOption(String name, LocalDate startDate, LocalDate endDate) {}
    public record ReportOption(String slug, String title) {}
    public record Options(LocalDate today, String defaultSession, List<SessionOption> sessions, List<ReportOption> reports) {}

    @Transactional(readOnly = true)
    public Options options() {
        LocalDate today = LocalDate.now(clock);
        List<SessionOption> list = new ArrayList<>(sessions.findAllByOrderByStartDateDesc().stream()
                .map(s -> new SessionOption(s.getName(), s.getStartDate(), s.getEndDate())).toList());
        if (list.isEmpty()) {
            int start = startYearOf(today);
            for (int y = start; y > start - 5; y--) list.add(standardSession(y));
        }
        String current = resolveSession(null, today).name();
        List<ReportOption> reports = Arrays.stream(ReportKind.values()).map(k -> new ReportOption(k.slug(), k.title())).toList();
        return new Options(today, current, list, reports);
    }

    /**
     * A session by name: a teaching-calendar session when one has that name, otherwise "YYYY/YYYY" taken as
     * 1 October to 30 September. With no name, the session the date falls in.
     */
    SessionOption resolveSession(String name, LocalDate asAt) {
        List<AcademicSession> known = sessions.findAllByOrderByStartDateDesc();
        if (name == null || name.isBlank()) {
            return known.stream().filter(s -> !s.getStartDate().isAfter(asAt) && !s.getEndDate().isBefore(asAt))
                    .findFirst().map(s -> new SessionOption(s.getName(), s.getStartDate(), s.getEndDate()))
                    .orElseGet(() -> standardSession(startYearOf(asAt)));
        }
        String n = name.trim();
        Optional<AcademicSession> match = known.stream().filter(s -> s.getName().equalsIgnoreCase(n)).findFirst();
        if (match.isPresent()) return new SessionOption(match.get().getName(), match.get().getStartDate(), match.get().getEndDate());
        Matcher m = SESSION.matcher(n);
        if (m.matches() && Integer.parseInt(m.group(2)) == Integer.parseInt(m.group(1)) + 1) {
            return standardSession(Integer.parseInt(m.group(1)));
        }
        throw new IllegalArgumentException("Give the session as YYYY/YYYY, for example 2026/2027.");
    }

    private static int startYearOf(LocalDate d) { return d.getMonthValue() >= 10 ? d.getYear() : d.getYear() - 1; }

    private static SessionOption standardSession(int startYear) {
        return new SessionOption(startYear + "/" + (startYear + 1), LocalDate.of(startYear, 10, 1), LocalDate.of(startYear + 1, 9, 30));
    }

    // ---- export ----

    public record ReportFile(String fileName, String contentType, byte[] bytes, int rows) {}

    @Transactional(readOnly = true, timeout = 600)
    public ReportFile export(ReportKind kind, ReportFormat format, LocalDate asAt, String session, String generatedBy) {
        long started = System.nanoTime();
        ReportDocument doc = build(kind, asAt, session, generatedBy);
        Branding b = branding.branding();
        byte[] bytes = format == ReportFormat.PDF
                ? ReportPdf.render(doc, b, logo(), clock.getZone())
                : ReportCsv.render(doc, clock.getZone());
        int rows = doc.sections().stream().mapToInt(s -> s.dataRows().size()).sum();
        log.info("Reports pack: {} ({}) as at {} for {} by {}: {} rows, {} bytes in {} ms", kind.slug(), format.extension(),
                doc.asAt(), doc.period().session(), generatedBy, rows, bytes.length, (System.nanoTime() - started) / 1_000_000);
        String file = kind.slug() + "_" + doc.asAt() + "." + format.extension();
        return new ReportFile(file, format.contentType(), bytes, rows);
    }

    private byte[] logo() {
        try {
            var l = branding.logo();
            if ("image/png".equals(l.contentType()) || "image/jpeg".equals(l.contentType())) return l.bytes();
        } catch (NoSuchElementException ignored) {
            // no logo uploaded
        }
        return null;
    }

    @Transactional(readOnly = true, timeout = 600)
    public ReportDocument build(ReportKind kind, LocalDate asAt, String session, String generatedBy) {
        LocalDate today = LocalDate.now(clock);
        LocalDate date = asAt == null ? today : asAt;
        if (date.isAfter(today)) throw new IllegalArgumentException("The \"as at\" date cannot be in the future.");
        SessionOption s = resolveSession(session, date);
        LocalDate to = s.endDate().isAfter(date) ? date : s.endDate();
        Period period = new Period(s.name(), s.startDate(), to);
        if ((kind == ReportKind.MOVEMENTS || kind == ReportKind.LEAVE_TRAINING) && to.isBefore(s.startDate())) {
            throw new IllegalArgumentException("The " + s.name() + " session starts after the \"as at\" date.");
        }
        Deadline deadline = new Deadline(clock, Duration.ofSeconds(Math.max(0, timeLimitSeconds)));
        UnitPlacement units = new UnitPlacement(orgUnits.findAll());
        List<String> notes = new ArrayList<>();
        List<Section> sections = switch (kind) {
            case NOMINAL_ROLL -> nominalRoll(date, units, deadline, notes);
            case STAFF_STRENGTH -> staffStrength(date, units, deadline, notes);
            case NUC_ACADEMIC_RETURN -> nucReturn(date, units, deadline, notes);
            case MOVEMENTS -> movements(period, units, deadline, notes);
            case LEAVE_TRAINING -> leaveAndTraining(period, deadline, notes);
        };
        return new ReportDocument(kind, b().name(), date, period, generatedBy, clock.instant(), sections, notes);
    }

    private Branding b() { return branding.branding(); }

    // ---- serving staff, a page at a time ----

    record StaffRow(long id, String staffNumber, String name, String gender, LocalDate dateOfBirth, UnitPlacement.Place place,
                    String category, String designation, AcademicRank rank, Integer grade, Integer step,
                    LocalDate firstAppointment, LocalDate presentAppointment, String qualification, QualBand band,
                    String mode, String status) {}

    /** Calls {@code sink} for everyone serving on the date: appointed by then and not yet past their last working day. */
    void eachServing(LocalDate asAt, UnitPlacement units, Deadline deadline, Consumer<StaffRow> sink) {
        Map<Long, LocalDate> leftOn = new HashMap<>();
        for (Object[] r : repo.separationDates(EFFECTIVE)) {
            if (r[0] == null || r[1] == null) continue;
            leftOn.merge(((Number) r[0]).longValue(), (LocalDate) r[1], (a, c) -> a.isBefore(c) ? a : c);
        }
        Pageable page = PageRequest.of(0, PAGE_SIZE);
        while (true) {
            deadline.check();
            Slice<StaffProfile> slice = repo.staffAppointedBy(asAt, page);
            List<StaffProfile> serving = slice.getContent().stream()
                    .filter(p -> isServing(p, asAt, leftOn.get(p.getId()))).toList();
            Map<Long, List<AcademicQualification>> quals = serving.isEmpty() ? Map.of()
                    : repo.qualificationsOf(serving.stream().map(StaffProfile::getId).toList()).stream()
                    .collect(Collectors.groupingBy(q -> q.getStaffProfile().getId()));
            for (StaffProfile p : serving) sink.accept(toRow(p, units, quals.getOrDefault(p.getId(), List.of()), leftOn.get(p.getId())));
            boolean more = slice.hasNext();
            if (em != null) em.clear();
            if (!more) break;
            page = slice.nextPageable();
        }
    }

    static boolean isServing(StaffProfile p, LocalDate asAt, LocalDate lastDay) {
        if (p.getDateOfHire() != null && p.getDateOfHire().isAfter(asAt)) return false;
        if (lastDay != null) return !lastDay.isBefore(asAt);
        return p.getEmploymentStatus() != EmploymentStatus.SEPARATED;
    }

    private static StaffRow toRow(StaffProfile p, UnitPlacement units, List<AcademicQualification> quals, LocalDate lastDay) {
        AcademicQualification top = highest(quals);
        String category = category(p);
        String status;
        if (p.getEmploymentStatus() == EmploymentStatus.SEPARATED) status = "Serving (left " + longDate(lastDay) + ")";
        else status = title(p.getEmploymentStatus()) + (lastDay != null ? " (last day " + longDate(lastDay) + ")" : "");
        return new StaffRow(p.getId(), p.getStaffNumber(), name(p), p.getGender() == null ? "" : title(p.getGender()),
                p.getDateOfBirth(), units.of(p.getOrgUnit()), category, p.getDesignation() == null ? "" : p.getDesignation(),
                ACADEMIC.equals(category) ? AcademicRank.fromDesignation(p.getDesignation()) : null,
                p.getGradeLevel(), p.getGradeStep(),
                p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire(),
                p.getDateAppointedToPresentPost(), describe(top), top == null ? QualBand.NONE : band(top.getDegree()),
                mode(p.getEmploymentType()), status);
    }

    private static int rankIndex(AcademicRank r) { return r == null ? RANKS.size() : RANKS.indexOf(r); }

    private static final Comparator<StaffRow> ROLL_ORDER = Comparator
            .comparing((StaffRow r) -> r.place().faculty(), Tally.FACULTY_ORDER)
            .thenComparing(r -> r.place().department(), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(r -> CATEGORIES.indexOf(r.category()))
            .thenComparing(r -> rankIndex(r.rank()))
            .thenComparing(r -> r.grade() == null ? 0 : -r.grade())
            .thenComparing(StaffRow::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(StaffRow::staffNumber);

    private static String rankLabel(AcademicRank r) {
        return r == AcademicRank.OTHER ? "Other / not recorded" : r == AcademicRank.READER ? "Reader" : r.label();
    }

    private static String gl(Integer grade) { return grade == null ? "Not recorded" : String.format("GL %02d", grade); }

    // ---- 1. nominal roll ----

    List<Section> nominalRoll(LocalDate asAt, UnitPlacement units, Deadline deadline, List<String> notes) {
        List<StaffRow> rows = new ArrayList<>();
        eachServing(asAt, units, deadline, rows::add);
        rows.sort(ROLL_ORDER);

        Section.Builder roll = Section.builder("Nominal roll")
                .column("S/N", 0.6f).column("Staff no.", 1.3f).column("Name", 2.0f).column("Gender", 0.9f)
                .column("Date of birth", 1.2f).column("Department / unit", 1.6f).column("Designation / rank", 1.8f)
                .column("Category", 1.7f).column("GL", 0.6f).column("Step", 0.6f).column("First appointment", 1.2f)
                .column("Present appointment", 1.2f).column("Highest qualification", 2.2f).column("Status", 2.0f);
        int width = 14;
        Tally.ByUnit totals = new Tally.ByUnit(List.of(ACADEMIC, SENIOR, JUNIOR, "Total"));
        String faculty = null;
        String dept = null;
        int deptCount = 0;
        int facultyCount = 0;
        int n = 0;
        for (StaffRow r : rows) {
            if (!r.place().faculty().equals(faculty) || !r.place().department().equals(dept)) {
                if (dept != null) roll.row(Row.subtotal(labelled(width, 2, "Total for " + dept + ": " + deptCount)));
                if (faculty != null && !r.place().faculty().equals(faculty)) {
                    roll.row(Row.subtotal(labelled(width, 2, "Total for " + faculty + ": " + facultyCount)));
                    facultyCount = 0;
                }
                faculty = r.place().faculty();
                dept = r.place().department();
                deptCount = 0;
                roll.row(Row.group(faculty + " / " + dept));
            }
            n++;
            deptCount++;
            facultyCount++;
            roll.row(Row.data(List.of(String.valueOf(n), r.staffNumber(), r.name(), r.gender(), date(r.dateOfBirth()),
                    r.place().unit(), r.designation(), r.category(), r.grade() == null ? "" : String.valueOf(r.grade()),
                    r.step() == null ? "" : String.valueOf(r.step()), date(r.firstAppointment()), date(r.presentAppointment()),
                    r.qualification(), r.status())));
            long[] t = totals.row(r.place());
            t[CATEGORIES.indexOf(r.category())]++;
            t[3]++;
        }
        if (dept != null) roll.row(Row.subtotal(labelled(width, 2, "Total for " + dept + ": " + deptCount)));
        if (faculty != null) roll.row(Row.subtotal(labelled(width, 2, "Total for " + faculty + ": " + facultyCount)));
        roll.row(Row.total(labelled(width, 2, "Total serving staff: " + n)));
        roll.note("State of origin is not recorded in UniService, so it is not shown.");

        notes.add("Serving staff are those appointed on or before " + longDate(asAt) + " who had not passed their last working day.");
        notes.add("Unit, designation, grade level and qualifications are as currently recorded.");
        notes.add("Non-teaching staff on grade level " + JUNIOR_MAX_GRADE + " or below are counted as junior staff; the rest as senior non-teaching staff.");
        return List.of(roll.build(), totals.toSection("Totals by faculty and department"));
    }

    private static List<String> labelled(int width, int at, String label) {
        List<String> cells = new ArrayList<>(Collections.nCopies(width, ""));
        cells.set(at, label);
        return cells;
    }

    // ---- 2. staff strength ----

    List<Section> staffStrength(LocalDate asAt, UnitPlacement units, Deadline deadline, List<String> notes) {
        List<String> catCols = List.of(ACADEMIC, SENIOR, JUNIOR, "Total");
        Tally.ByUnit byUnit = new Tally.ByUnit(catCols);
        List<String> genders = List.of("Male", "Female", "Other / not recorded");
        Tally.ByKey byRank = new Tally.ByKey(List.of("Male", "Female", "Other / not recorded", "Total"),
                RANKS.stream().map(ReportsPackService::rankLabel).toList());
        Tally.ByKey byGender = new Tally.ByKey(catCols, genders);
        Tally.ByKey byGrade = new Tally.ByKey(catCols, List.of());
        eachServing(asAt, units, deadline, r -> {
            int c = CATEGORIES.indexOf(r.category());
            long[] u = byUnit.row(r.place());
            u[c]++;
            u[3]++;
            int g = r.gender().equals("Male") ? 0 : r.gender().equals("Female") ? 1 : 2;
            byGender.add(genders.get(g), c, 1);
            byGender.add(genders.get(g), 3, 1);
            byGrade.add(gl(r.grade()), c, 1);
            byGrade.add(gl(r.grade()), 3, 1);
            if (r.rank() != null) {
                byRank.add(rankLabel(r.rank()), g, 1);
                byRank.add(rankLabel(r.rank()), 3, 1);
            }
        });
        byGrade.sort(Comparator.comparing((String k) -> k.startsWith("GL") ? 0 : 1).thenComparing(Comparator.naturalOrder()));
        notes.add("Counts are of staff serving on " + longDate(asAt) + ".");
        notes.add("Non-teaching staff on grade level " + JUNIOR_MAX_GRADE + " or below are counted as junior staff; the rest as senior non-teaching staff.");
        notes.add("Academic ranks are read from each staff member's designation.");
        return List.of(byUnit.toSection("By faculty / department and category"),
                byRank.toSection("Academic staff by rank", "Rank", 2.4f),
                byGender.toSection("By gender", "Gender", 2.4f),
                byGrade.toSection("By grade level", "Grade level", 2.4f));
    }

    // ---- 3. NUC academic staff return ----

    List<Section> nucReturn(LocalDate asAt, UnitPlacement units, Deadline deadline, List<String> notes) {
        List<String> rankCols = List.of("Prof.", "Reader", "SL", "L I", "L II", "AL", "GA", "Other");
        List<String> cols = new ArrayList<>(rankCols);
        cols.addAll(List.of("Total", "PhD", "Masters", "Other qual.", "Full-time", "Contract", "Part-time / visiting"));
        Tally.ByUnit byDept = new Tally.ByUnit(cols);
        List<String> qualCols = new ArrayList<>(List.of("PhD", "Masters", "Other", "Not recorded", "Total"));
        qualCols.addAll(MODES);
        Tally.ByKey byRank = new Tally.ByKey(qualCols, RANKS.stream().map(ReportsPackService::rankLabel).toList());
        eachServing(asAt, units, deadline, r -> {
            if (r.rank() == null) return;
            long[] d = byDept.row(r.place());
            d[RANKS.indexOf(r.rank())]++;
            d[8]++;
            d[r.band() == QualBand.PHD ? 9 : r.band() == QualBand.MASTERS ? 10 : 11]++;
            d[12 + MODES.indexOf(r.mode())]++;
            String key = rankLabel(r.rank());
            byRank.add(key, r.band().ordinal(), 1);
            byRank.add(key, 4, 1);
            byRank.add(key, 5 + MODES.indexOf(r.mode()), 1);
        });
        notes.add("Academic staff serving on " + longDate(asAt) + ", by the rank read from their designation.");
        notes.add("Prof. = Professor, SL = Senior Lecturer, L I / L II = Lecturer I / II, AL = Assistant Lecturer, GA = Graduate Assistant. "
                + "Reader includes Associate Professor.");
        notes.add("Highest qualification is taken from the qualifications on each profile; \"Other qual.\" includes staff with none recorded.");
        return List.of(byDept.toSection("Academic staff by department and rank"),
                byRank.toSection("Academic staff by rank, qualification and mode of employment", "Rank", 2.4f));
    }

    // ---- 4. movements ----

    private record Movement(String type, StaffProfile staff, String detail, LocalDate date) {}

    static final List<String> MOVEMENT_TYPES = List.of("Appointments", "Promotions", "Transfers", "Retirements",
            "Resignations", "Deaths", "Dismissals", "Terminations", "Ends of contract");

    List<Section> movements(Period period, UnitPlacement units, Deadline deadline, List<String> notes) {
        ZoneId zone = clock.getZone();
        Instant from = period.from().atStartOfDay(zone).toInstant();
        Instant to = period.to().plusDays(1).atStartOfDay(zone).toInstant();
        List<Movement> all = new ArrayList<>();

        for (StaffProfile p : repo.appointedBetween(period.from(), period.to())) {
            all.add(new Movement("Appointments", p, mode(p.getEmploymentType()), p.getDateOfHire()));
        }
        deadline.check();
        for (PromotionApplication a : repo.promotionsBetween(PROMOTED, from, to)) {
            all.add(new Movement("Promotions", a.getStaffProfile(),
                    "GL " + a.getCurrentGradeLevel() + " to GL " + a.getRequestedGradeLevel(), a.getReviewedAt().atZone(zone).toLocalDate()));
        }
        deadline.check();
        for (ProfileChangeRequest c : repo.changesBetween(ChangeType.ORG_UNIT, ChangeStatus.APPROVED, from, to)) {
            String was = units.nameOfCode(value(c.getPreviousValues()));
            String now = units.nameOfCode(value(c.getRequestedValues()));
            all.add(new Movement("Transfers", c.getStaffProfile(),
                    (was.isEmpty() ? "" : "From " + was + " ") + "to " + now, c.getReviewedAt().atZone(zone).toLocalDate()));
        }
        deadline.check();
        for (SeparationRequest s : repo.separationsBetween(EFFECTIVE, period.from(), period.to())) {
            String type = switch (s.getSeparationType()) {
                case RETIREMENT -> "Retirements";
                case RESIGNATION -> "Resignations";
                case DECEASED -> "Deaths";
                case TERMINATION -> "Terminations";
                case CONTRACT_END -> "Ends of contract";
            };
            String detail = s.getStatus() == SeparationStatus.COMPLETED ? "Completed" : "Approved, clearance in progress";
            all.add(new Movement(type, s.getStaffProfile(), detail, s.getLastWorkingDay()));
        }
        deadline.check();
        for (DisciplinaryCase d : repo.outcomesBetween(CaseOutcome.DISMISSAL, from, to)) {
            if (d.getAppealOutcome() == AppealOutcome.OVERTURNED) continue;
            String detail = title(d.getCategory()) + (d.getAppealOutcome() == AppealOutcome.UPHELD ? " (upheld on appeal)" : "");
            all.add(new Movement("Dismissals", d.getStaffProfile(), detail, d.getDecidedAt().atZone(zone).toLocalDate()));
        }

        Tally.ByKey summary = new Tally.ByKey(List.of(ACADEMIC, SENIOR, JUNIOR, "Total"), MOVEMENT_TYPES);
        Map<String, List<Movement>> byType = new LinkedHashMap<>();
        for (String t : MOVEMENT_TYPES) byType.put(t, new ArrayList<>());
        for (Movement m : all) {
            byType.get(m.type()).add(m);
            summary.add(m.type(), CATEGORIES.indexOf(category(m.staff())), 1);
            summary.add(m.type(), 3, 1);
        }
        List<Section> out = new ArrayList<>();
        out.add(summary.toSection("Summary", "Movement", 2.4f));
        byType.forEach((type, list) -> {
            list.sort(Comparator.comparing(Movement::date).thenComparing(m -> name(m.staff())));
            Section.Builder s = Section.builder(type).column("S/N", 0.5f).column("Staff no.", 1.2f).column("Name", 2.2f)
                    .column("Faculty / department", 2.6f).column("Designation", 1.8f).column("Category", 1.3f)
                    .column("Details", 2.2f).column("Date", 1.1f);
            int n = 0;
            for (Movement m : list) {
                UnitPlacement.Place place = units.of(m.staff().getOrgUnit());
                s.row(Row.data(List.of(String.valueOf(++n), m.staff().getStaffNumber(), name(m.staff()),
                        place.faculty() + " / " + place.department(),
                        m.staff().getDesignation() == null ? "" : m.staff().getDesignation(),
                        category(m.staff()), m.detail(), date(m.date()))));
            }
            s.row(Row.total(List.of("", "", "Total: " + n, "", "", "", "", "")));
            out.add(s.build());
        });
        notes.add("Movements dated from " + longDate(period.from()) + " to " + longDate(period.to()) + ".");
        notes.add("Appointments are by date of hire; promotions by the date they were approved; transfers are approved changes of unit; "
                + "separations by the last working day; dismissals by the date of the disciplinary decision, unless overturned on appeal.");
        notes.add("Unit, designation and category are as currently recorded.");
        return out;
    }

    private String value(String values) {
        if (values == null || values.isBlank()) return "";
        try {
            Map<String, Object> m = json.readValue(values, new TypeReference<Map<String, Object>>() {});
            Object v = m.get("orgUnitCode");
            return v == null ? "" : v.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---- 5. leave and training ----

    List<Section> leaveAndTraining(Period period, Deadline deadline, List<String> notes) {
        List<String> leaveCols = List.of("Approved requests", "Staff", "Days in period");
        Tally.ByKey byType = new Tally.ByKey(leaveCols, Arrays.stream(LeaveType.values()).map(StaffFacts::title).toList());
        Tally.ByKey byCategory = new Tally.ByKey(leaveCols, CATEGORIES);
        Map<String, Set<Long>> staffByType = new HashMap<>();
        Map<String, Set<Long>> staffByCategory = new HashMap<>();
        Set<Long> leaveStaff = new HashSet<>();
        for (LeaveRequest l : repo.leaveOverlapping(LeaveStatus.APPROVED, period.from(), period.to())) {
            String type = title(l.getLeaveType());
            String cat = category(l.getStaffProfile());
            long days = daysInPeriod(l, period.from(), period.to());
            Long staffId = l.getStaffProfile().getId();
            byType.add(type, 0, 1);
            byType.add(type, 2, days);
            byCategory.add(cat, 0, 1);
            byCategory.add(cat, 2, days);
            if (staffByType.computeIfAbsent(type, k -> new HashSet<>()).add(staffId)) byType.add(type, 1, 1);
            if (staffByCategory.computeIfAbsent(cat, k -> new HashSet<>()).add(staffId)) byCategory.add(cat, 1, 1);
            leaveStaff.add(staffId);
        }
        deadline.check();
        Section leaveType = withStaffTotal(byType.toSection("Leave taken by type", "Leave type", 2.4f, Set.of(0, 2), "Total"), 2, leaveStaff.size());
        Section leaveCat = withStaffTotal(byCategory.toSection("Leave taken by staff category", "Category", 2.4f, Set.of(0, 2), "Total"), 2, leaveStaff.size());

        Section.Builder programmes = Section.builder("Training programmes").column("Programme", 3f).column("Type", 1.2f)
                .column("Provider", 1.8f).column("Start", 1.1f).column("End", 1.1f).column("Hours", 0.7f)
                .column("Enrolled", 0.9f).column("Attended", 0.9f).column("No-show", 0.9f).column("Training hours", 1.1f);
        Tally.ByKey trainingType = new Tally.ByKey(List.of("Programmes", "Enrolled", "Attended", "Training hours"),
                Arrays.stream(TrainingType.values()).map(StaffFacts::title).toList());
        Tally.ByKey trainingCat = new Tally.ByKey(List.of("Attendances", "Staff trained", "Training hours"), CATEGORIES);
        Map<String, Set<Long>> trainedByCat = new HashMap<>();
        Map<Long, List<TrainingEnrollment>> byProgramme = new LinkedHashMap<>();
        Map<Long, TrainingProgram> programs = new HashMap<>();
        for (TrainingEnrollment e : repo.trainingStartingBetween(period.from(), period.to())) {
            if (e.getProgram().getStatus() == ProgramStatus.CANCELLED) continue;
            programs.putIfAbsent(e.getProgram().getId(), e.getProgram());
            byProgramme.computeIfAbsent(e.getProgram().getId(), k -> new ArrayList<>()).add(e);
        }
        long[] totals = new long[4];
        for (var entry : byProgramme.entrySet()) {
            TrainingProgram pr = programs.get(entry.getKey());
            int hours = pr.getDurationHours() == null ? 0 : pr.getDurationHours();
            long enrolled = entry.getValue().stream().filter(e -> EnrollmentStatus.SEATED.contains(e.getStatus())).count();
            long attended = entry.getValue().stream().filter(e -> e.getStatus() == EnrollmentStatus.ATTENDED).count();
            long noShow = entry.getValue().stream().filter(e -> e.getStatus() == EnrollmentStatus.NO_SHOW).count();
            programmes.row(Row.data(List.of(pr.getTitle(), title(pr.getTrainingType()), pr.getProvider() == null ? "" : pr.getProvider(),
                    date(pr.getStartDate()), date(pr.getEndDate()), String.valueOf(hours), String.valueOf(enrolled),
                    String.valueOf(attended), String.valueOf(noShow), String.valueOf(attended * hours))));
            totals[0] += enrolled;
            totals[1] += attended;
            totals[2] += noShow;
            totals[3] += attended * hours;
            String type = title(pr.getTrainingType());
            trainingType.add(type, 0, 1);
            trainingType.add(type, 1, enrolled);
            trainingType.add(type, 2, attended);
            trainingType.add(type, 3, attended * hours);
            for (TrainingEnrollment e : entry.getValue()) {
                if (e.getStatus() != EnrollmentStatus.ATTENDED) continue;
                String cat = category(e.getStaffProfile());
                trainingCat.add(cat, 0, 1);
                trainingCat.add(cat, 2, hours);
                if (trainedByCat.computeIfAbsent(cat, k -> new HashSet<>()).add(e.getStaffProfile().getId())) trainingCat.add(cat, 1, 1);
            }
        }
        programmes.row(Row.total(List.of("Total: " + byProgramme.size() + " programmes", "", "", "", "", "",
                String.valueOf(totals[0]), String.valueOf(totals[1]), String.valueOf(totals[2]), String.valueOf(totals[3]))));
        long trainedStaff = trainedByCat.values().stream().flatMap(Set::stream).distinct().count();

        notes.add("Approved leave and training programmes from " + longDate(period.from()) + " to " + longDate(period.to()) + ".");
        notes.add("Leave that runs over the start or end of the period is counted pro rata for the days inside it. "
                + "Days are working days where recorded.");
        notes.add("Training counts programmes starting in the period; cancelled programmes are left out. "
                + "Enrolled counts approved places; training hours are attendances times programme hours.");
        return List.of(leaveType, leaveCat, programmes.build(),
                trainingType.toSection("Training by type", "Type", 2.4f),
                withStaffTotal(trainingCat.toSection("Training attendance by staff category", "Category", 2.4f, Set.of(0, 2), "Total"), 2, trainedStaff));
    }

    /** Fills a distinct-staff column's total, which cannot be the sum of its rows. */
    private static Section withStaffTotal(Section s, int cell, long staff) {
        List<Row> rows = new ArrayList<>(s.rows());
        Row total = rows.remove(rows.size() - 1);
        List<String> cells = new ArrayList<>(total.cells());
        cells.set(cell, String.valueOf(staff));
        rows.add(Row.total(cells));
        return new Section(s.heading(), s.columns(), s.weights(), rows, s.notes());
    }

    static long daysInPeriod(LeaveRequest l, LocalDate from, LocalDate to) {
        int recorded = l.getWorkingDays() != null ? l.getWorkingDays() : l.getNumberOfDays();
        LocalDate s = l.getStartDate().isBefore(from) ? from : l.getStartDate();
        LocalDate e = l.getEndDate().isAfter(to) ? to : l.getEndDate();
        long overlap = ChronoUnit.DAYS.between(s, e) + 1;
        long whole = ChronoUnit.DAYS.between(l.getStartDate(), l.getEndDate()) + 1;
        if (overlap <= 0) return 0;
        if (overlap >= whole) return recorded;
        return Math.round(recorded * (double) overlap / whole);
    }

    // ---- time limit ----

    /** Thrown when a report runs past its time limit. */
    public static class ReportTimeoutException extends RuntimeException {
        public ReportTimeoutException(String message) { super(message); }
    }

    static final class Deadline {
        private final Clock clock;
        private final Instant end;
        private final Duration limit;

        Deadline(Clock clock, Duration limit) {
            this.clock = clock;
            this.limit = limit;
            this.end = clock.instant().plus(limit);
        }

        void check() {
            if (!clock.instant().isBefore(end)) {
                throw new ReportTimeoutException("The report took longer than " + limit.toSeconds()
                        + " seconds and was stopped. Try again later, or ask an administrator to raise the limit.");
            }
        }
    }

}
