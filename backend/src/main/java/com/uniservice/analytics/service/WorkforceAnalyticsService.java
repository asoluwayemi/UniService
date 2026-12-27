package com.uniservice.analytics.service;

import com.uniservice.analytics.dto.WorkforceAnalytics;
import com.uniservice.analytics.dto.WorkforceAnalytics.*;
import com.uniservice.analytics.repository.WorkforceQueries;
import com.uniservice.analytics.repository.WorkforceQueries.*;
import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.Gender;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.teaching.dto.TeachingDtos.RollUp;
import com.uniservice.teaching.dto.TeachingDtos.RollUpRow;
import com.uniservice.teaching.entity.AcademicRank;
import com.uniservice.teaching.service.TeachingLoadService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds the workforce analytics dashboard from grouped queries ({@link WorkforceQueries}): the database counts and
 * sums, this class turns the groups into time series, rates and breakdowns. Results are cached for a few minutes per
 * set of filters, separately for viewers who may and may not see pay data.
 */
@Service
@RequiredArgsConstructor
public class WorkforceAnalyticsService {

    static final long CACHE_MILLIS = 5 * 60 * 1000L;
    static final int CACHE_MAX_ENTRIES = 200;
    static final int MAX_MONTHS = 180;
    static final int RETIREMENT_YEARS = 5;
    static final String UNASSIGNED = "Unassigned";

    private final WorkforceQueries queries;
    private final RetirementRule retirementRule;
    private final RetirementProperties retirementProperties;
    private final TeachingLoadService teaching;
    private final Clock clock;

    private record CacheEntry(long at, WorkforceAnalytics value) {}

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    /** Active units for the filter, by name. */
    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return queries.units().stream().filter(UnitRow::active)
                .map(u -> new UnitOption(u.id(), u.name(), u.parentId())).toList();
    }

    /**
     * The dashboard for the unit (with all its sub-units; null = the whole university), staff category (null = all)
     * and date range (defaults: 1 January three years ago to today). Pay figures only when {@code payVisible}.
     */
    @Transactional(readOnly = true)
    public WorkforceAnalytics analytics(Long unitId, StaffCategory category, LocalDate from, LocalDate to,
                                        boolean payVisible, User viewer) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : today.minusYears(3).withDayOfYear(1);
        if (start.isAfter(end)) throw new IllegalArgumentException("The start date must be on or before the end date");
        if (ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end)) >= MAX_MONTHS) {
            throw new IllegalArgumentException("Choose a date range of at most " + (MAX_MONTHS / 12) + " years");
        }

        String key = unitId + "|" + category + "|" + start + "|" + end + "|" + payVisible;
        long now = clock.millis();
        CacheEntry hit = cache.get(key);
        if (hit != null && now - hit.at() < CACHE_MILLIS) return hit.value();

        WorkforceAnalytics value = build(unitId, category, start, end, today, payVisible, viewer);
        if (cache.size() >= CACHE_MAX_ENTRIES) cache.clear();
        cache.put(key, new CacheEntry(now, value));
        return value;
    }

    /** Drops cached results, e.g. after a bulk import. */
    public void clearCache() { cache.clear(); }

    private WorkforceAnalytics build(Long unitId, StaffCategory category, LocalDate start, LocalDate end, LocalDate today,
                                     boolean payVisible, User viewer) {
        UnitTree tree = new UnitTree(queries.units());
        UnitRow root = null;
        Set<Long> unitIds = null;
        if (unitId != null) {
            root = tree.byId.get(unitId);
            if (root == null) throw new NoSuchElementException("Organization unit not found");
            unitIds = tree.subtree(unitId);
        }
        boolean leaf = root != null && tree.children(unitId).isEmpty();
        Scope scope = new Scope(unitIds, category);

        // headcount over time and turnover
        TreeMap<YearMonth, Integer> hires = new TreeMap<>();
        for (MonthCount m : queries.hiresByMonth(scope)) hires.merge(YearMonth.of(m.year(), m.month()), (int) m.count(), Integer::sum);
        TreeMap<YearMonth, Integer> exits = new TreeMap<>();
        TreeMap<YearMonth, Map<String, Integer>> exitTypes = new TreeMap<>();
        for (ExitCount e : queries.exitsByMonth(scope)) {
            YearMonth ym = YearMonth.of(e.year(), e.month());
            exits.merge(ym, (int) e.count(), Integer::sum);
            exitTypes.computeIfAbsent(ym, k -> new HashMap<>()).merge(e.type(), (int) e.count(), Integer::sum);
        }
        YearMonth first = YearMonth.from(start);
        YearMonth last = YearMonth.from(end);
        List<MonthPoint> headcount = new ArrayList<>();
        int running = upTo(hires, first.minusMonths(1)) - upTo(exits, first.minusMonths(1));
        int joiners = 0;
        int leavers = 0;
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
            int in = hires.getOrDefault(m, 0);
            int out = exits.getOrDefault(m, 0);
            running += in - out;
            joiners += in;
            leavers += out;
            headcount.add(new MonthPoint(m.toString(), running, in, out));
        }
        int openingRange = upTo(hires, first.minusMonths(1)) - upTo(exits, first.minusMonths(1));
        Double rangeRate = rate(leavers, openingRange, running);

        List<YearTurnover> turnover = new ArrayList<>();
        for (int y = start.getYear(); y <= end.getYear(); y++) {
            YearMonth yearStart = YearMonth.of(y, 1);
            YearMonth yearEnd = y == end.getYear() ? last : YearMonth.of(y, 12);
            int opening = upTo(hires, yearStart.minusMonths(1)) - upTo(exits, yearStart.minusMonths(1));
            int closing = upTo(hires, yearEnd) - upTo(exits, yearEnd);
            int in = between(hires, yearStart, yearEnd);
            int out = between(exits, yearStart, yearEnd);
            Map<String, Integer> reasons = new HashMap<>();
            exitTypes.subMap(yearStart, true, yearEnd, true).values().forEach(m -> m.forEach((k, v) -> reasons.merge(k, v, Integer::sum)));
            List<Slice> byReason = Arrays.stream(SeparationType.values())
                    .filter(t -> reasons.containsKey(t.name()))
                    .map(t -> new Slice(t.name(), label(t.name()), reasons.get(t.name()), false)).toList();
            turnover.add(new YearTurnover(y, opening, closing, in, out, rate(out, opening, closing), byReason));
        }

        Mix mix = mix(scope, today, tree, leaf);
        List<RetirementWindow> retirements = retirements(scope, today);
        Vacancies vacancies = vacancies(scope, tree);
        List<LeaveRow> leave = leave(scope, start, end);
        Pay pay = payVisible ? pay(scope, first, last, tree, root) : null;
        Teaching teachingLoad = category == StaffCategory.NON_ACADEMIC ? null : teaching(unitIds, viewer);

        int retiring = retirements.stream().mapToInt(RetirementWindow::total).sum();
        Summary summary = new Summary(mix.total(), joiners, leavers, rangeRate, retiring, vacancies.approved(), vacancies.vacant());
        Filters filters = new Filters(unitId, root == null ? null : root.name(), leaf, category == null ? null : category.name(), start, end);
        return new WorkforceAnalytics(filters, Instant.now(clock), payVisible, summary, headcount, turnover, mix, retirements,
                vacancies, leave, pay, teachingLoad);
    }

    // ---- staff mix ----

    private Mix mix(Scope scope, LocalDate today, UnitTree tree, boolean leaf) {
        List<MixCount> rows = queries.currentMix(scope, today);
        int total = (int) rows.stream().mapToLong(MixCount::count).sum();

        Map<String, Long> cat = sum(rows, MixCount::category);
        List<Slice> byCategory = Arrays.stream(StaffCategory.values()).filter(c -> cat.containsKey(c.name()))
                .map(c -> new Slice(c.name(), label(c.name()), cat.get(c.name()).intValue(), false)).toList();

        List<String> genderKeys = new ArrayList<>(Arrays.stream(Gender.values()).map(Enum::name).toList());
        genderKeys.add(WorkforceQueries.NOT_RECORDED);
        Function<MixCount, String> gender = r -> r.gender() == null ? WorkforceQueries.NOT_RECORDED : r.gender();
        List<String> ageKeys = WorkforceQueries.AGE_BANDS;

        List<Slice> byGender = slices(ordered(genderKeys, sum(rows, gender)), leaf, true);
        List<Slice> byAge = slices(ordered(ageKeys, sum(rows, MixCount::ageBand)), leaf, false);

        Map<String, Long> grades = new HashMap<>();
        for (KeyCount k : queries.currentByGrade(scope)) grades.merge(k.key() == null ? WorkforceQueries.NOT_RECORDED : k.key(), k.count(), Long::sum);
        List<String> gradeKeys = grades.keySet().stream()
                .sorted(Comparator.comparing((String g) -> g.equals(WorkforceQueries.NOT_RECORDED) ? Integer.MAX_VALUE : Integer.parseInt(g)))
                .toList();
        List<Slice> byGrade = gradeKeys.stream().map(g -> new Slice(g,
                g.equals(WorkforceQueries.NOT_RECORDED) ? g : "Grade level " + g, grades.get(g).intValue(), false)).toList();

        Map<Integer, Long> quals = new HashMap<>();
        for (KeyCount k : queries.currentByQualification(scope)) quals.merge(Integer.parseInt(k.key()), k.count(), Long::sum);
        List<Slice> byQualification = new ArrayList<>();
        for (int lvl = WorkforceQueries.QUALIFICATION_LEVELS.size() - 1; lvl >= 0; lvl--) {
            Long n = quals.get(lvl);
            if (n != null && n > 0) {
                String name = WorkforceQueries.QUALIFICATION_LEVELS.get(lvl);
                byQualification.add(new Slice(String.valueOf(lvl), name, n.intValue(), false));
            }
        }

        List<Slice> byRank = List.of();
        if (scope.category() == null || scope.category() == StaffCategory.ACADEMIC) {
            Map<AcademicRank, Long> ranks = new EnumMap<>(AcademicRank.class);
            for (KeyCount k : queries.currentAcademicByDesignation(scope)) ranks.merge(AcademicRank.fromDesignation(k.key()), k.count(), Long::sum);
            byRank = ranks.entrySet().stream().map(e -> new Slice(e.getKey().name(), e.getKey().label(), e.getValue().intValue(), false)).toList();
        }

        Map<Long, List<MixCount>> byUnit = new HashMap<>();
        for (MixCount r : rows) byUnit.computeIfAbsent(r.unitId() == null ? -1L : r.unitId(), k -> new ArrayList<>()).add(r);
        List<UnitBreakdown> genderByUnit = new ArrayList<>();
        List<UnitBreakdown> ageByUnit = new ArrayList<>();
        for (Map.Entry<Long, List<MixCount>> e : byUnit.entrySet()) {
            Long id = e.getKey() == -1L ? null : e.getKey();
            String name = id == null ? UNASSIGNED : tree.name(id);
            genderByUnit.add(breakdown(id, name, ordered(genderKeys, sum(e.getValue(), gender))));
            ageByUnit.add(breakdown(id, name, ordered(ageKeys, sum(e.getValue(), MixCount::ageBand))));
        }
        Comparator<UnitBreakdown> byName = Comparator.comparing(UnitBreakdown::unitName, String.CASE_INSENSITIVE_ORDER);
        genderByUnit.sort(byName);
        ageByUnit.sort(byName);
        return new Mix(total, byCategory, byGrade, byGender, byAge, byQualification, byRank, genderKeys, genderByUnit, ageKeys, ageByUnit);
    }

    /** Totals slices; at the lowest unit level they are as identifying as a unit row, so they are suppressed the same way. */
    private static List<Slice> slices(LinkedHashMap<String, Long> counts, boolean suppress, boolean enumLabels) {
        List<Cell> cells = suppress ? suppressed(counts) : counts.entrySet().stream()
                .map(e -> new Cell(e.getKey(), e.getValue().intValue(), false)).toList();
        return cells.stream().filter(c -> c.suppressed() || c.count() > 0)
                .map(c -> new Slice(c.key(), enumLabels && !c.key().equals(WorkforceQueries.NOT_RECORDED) ? label(c.key()) : c.key(),
                        c.count(), c.suppressed())).toList();
    }

    private static UnitBreakdown breakdown(Long unitId, String name, LinkedHashMap<String, Long> counts) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        boolean small = total > 0 && total < WorkforceAnalytics.SUPPRESS_BELOW;
        return new UnitBreakdown(unitId, name, small ? null : (int) total, small, suppressed(counts));
    }

    /**
     * Cells of 1 to 4 people are shown as "&lt;5". When only one cell in a row is hidden its value could be worked out
     * from the row total, so the next smallest non-zero cell is hidden too.
     */
    static List<Cell> suppressed(LinkedHashMap<String, Long> counts) {
        Set<String> hidden = new HashSet<>();
        counts.forEach((k, v) -> { if (v > 0 && v < WorkforceAnalytics.SUPPRESS_BELOW) hidden.add(k); });
        if (hidden.size() == 1) {
            counts.entrySet().stream().filter(e -> e.getValue() > 0 && !hidden.contains(e.getKey()))
                    .min(Map.Entry.comparingByValue()).ifPresent(e -> hidden.add(e.getKey()));
        }
        List<Cell> out = new ArrayList<>();
        counts.forEach((k, v) -> out.add(hidden.contains(k) ? new Cell(k, null, true) : new Cell(k, v.intValue(), false)));
        return out;
    }

    // ---- retirements ----

    private List<RetirementWindow> retirements(Scope scope, LocalDate today) {
        LocalDate horizon = today.plusYears(RETIREMENT_YEARS);
        int youngestAge = Math.min(retirementProperties.getRetirementAge(), retirementProperties.getProfessorialRetirementAge());
        LocalDate dobCut = horizon.minusYears(youngestAge);
        LocalDate serviceCut = horizon.minusYears(retirementProperties.getMaxServiceYears());
        int[] academic = new int[RETIREMENT_YEARS + 1];
        int[] other = new int[RETIREMENT_YEARS + 1];
        for (RetirementCandidate c : queries.retirementCandidates(scope, dobCut, serviceCut)) {
            StaffProfile p = StaffProfile.builder()
                    .category(c.category() == null ? null : StaffCategory.valueOf(c.category()))
                    .employmentType(c.employmentType() == null ? null : EmploymentType.valueOf(c.employmentType()))
                    .designation(c.designation()).cadre(c.cadre()).dateOfBirth(c.dateOfBirth())
                    .dateOfFirstAppointment(c.dateOfFirstAppointment()).dateOfHire(c.dateOfHire()).build();
            RetirementRule.Result r = retirementRule.retirement(p);
            if (r == null || r.date() == null || r.date().isBefore(today) || r.date().isAfter(horizon)) continue;
            int years = 1;
            while (r.date().isAfter(today.plusYears(years))) years++;
            if (p.getCategory() == StaffCategory.ACADEMIC) academic[years]++; else other[years]++;
        }
        List<RetirementWindow> out = new ArrayList<>();
        for (int y = 1; y <= RETIREMENT_YEARS; y++) {
            String label = y == 1 ? "Within 1 year" : (y - 1) + " to " + y + " years";
            out.add(new RetirementWindow(y, label, y == 1 ? today : today.plusYears(y - 1).plusDays(1), today.plusYears(y),
                    academic[y], other[y], academic[y] + other[y]));
        }
        return out;
    }

    // ---- establishment ----

    private Vacancies vacancies(Scope scope, UnitTree tree) {
        Map<String, Long> holders = new HashMap<>();
        for (HolderCount h : queries.holders(scope)) holders.merge(postKey(h.unitId(), h.designation()), h.count(), Long::sum);
        Map<Long, int[]> byUnit = new HashMap<>(); // approved, filled, vacant, over
        for (PostCount p : queries.posts(scope)) {
            int filled = holders.getOrDefault(postKey(p.unitId(), p.designation()), 0L).intValue();
            int[] t = byUnit.computeIfAbsent(p.unitId(), k -> new int[4]);
            t[0] += p.approved();
            t[1] += filled;
            t[2] += Math.max(0, p.approved() - filled);
            t[3] += Math.max(0, filled - p.approved());
        }
        List<VacancyUnit> units = byUnit.entrySet().stream()
                .map(e -> new VacancyUnit(e.getKey(), tree.name(e.getKey()), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]))
                .sorted(Comparator.comparingInt(VacancyUnit::vacant).reversed()
                        .thenComparing(VacancyUnit::unitName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new Vacancies(units.stream().mapToInt(VacancyUnit::approved).sum(), units.stream().mapToInt(VacancyUnit::filled).sum(),
                units.stream().mapToInt(VacancyUnit::vacant).sum(), units.stream().mapToInt(VacancyUnit::over).sum(), units);
    }

    /** Same matching as the establishment: unit plus designation, case and spacing ignored. */
    static String postKey(Long unitId, String designation) {
        return unitId + "|" + (designation == null ? "" : designation.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
    }

    // ---- leave ----

    private List<LeaveRow> leave(Scope scope, LocalDate start, LocalDate end) {
        Map<String, LeaveCount> rows = queries.leaveByType(scope, start, end).stream()
                .collect(Collectors.toMap(LeaveCount::type, r -> r, (a, b) -> new LeaveCount(a.type(), a.days() + b.days(), a.requests() + b.requests())));
        return Arrays.stream(LeaveType.values()).filter(t -> rows.containsKey(t.name()))
                .map(t -> new LeaveRow(t.name(), label(t.name()), rows.get(t.name()).days(), rows.get(t.name()).requests())).toList();
    }

    // ---- pay ----

    private Pay pay(Scope scope, YearMonth first, YearMonth last, UnitTree tree, UnitRow root) {
        String fromP = first.toString();
        String toP = last.toString();
        Long level = root != null ? root.id() : tree.singleTop();
        Map<String, BigDecimal[]> amounts = new TreeMap<>(); // key month|groupId -> gross, employer, otAmount, otHours
        Map<String, long[]> counts = new HashMap<>();
        Map<Long, String> groups = new HashMap<>();
        for (CostCount c : queries.payrollByPeriodAndUnit(scope, fromP, toP)) {
            String k = costKey(c, tree, level, groups);
            add(amounts, k, 0, c.amount());
            add(amounts, k, 1, c.secondAmount());
            counts.computeIfAbsent(k, x -> new long[2])[0] += c.count();
        }
        for (CostCount c : queries.overtimeByPeriodAndUnit(scope, fromP, toP)) {
            String k = costKey(c, tree, level, groups);
            add(amounts, k, 2, c.amount());
            add(amounts, k, 3, c.secondAmount());
            counts.computeIfAbsent(k, x -> new long[2])[1] += c.count();
        }
        List<CostRow> rows = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> e : amounts.entrySet()) {
            String[] parts = e.getKey().split("\\|", 2);
            Long gid = parts[1].isEmpty() ? null : Long.valueOf(parts[1]);
            BigDecimal[] a = e.getValue();
            long[] n = counts.getOrDefault(e.getKey(), new long[2]);
            rows.add(new CostRow(parts[0], gid, gid == null ? UNASSIGNED : groups.get(gid), a[0], a[1], n[0], a[2], a[3], n[1]));
        }
        rows.sort(Comparator.comparing(CostRow::month).thenComparing(CostRow::unitName, String.CASE_INSENSITIVE_ORDER));
        List<UnitRef> units = rows.stream().map(r -> new UnitRef(r.unitId(), r.unitName())).distinct()
                .sorted(Comparator.comparing(UnitRef::name, String.CASE_INSENSITIVE_ORDER)).toList();
        List<String> months = new ArrayList<>();
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) months.add(m.toString());
        return new Pay(months, units, rows, total(rows, CostRow::payrollGross), total(rows, CostRow::employerCost),
                total(rows, CostRow::overtimeAmount));
    }

    private static String costKey(CostCount c, UnitTree tree, Long level, Map<Long, String> groups) {
        Long g = c.unitId() == null ? null : tree.groupOf(c.unitId(), level);
        if (g != null) groups.putIfAbsent(g, tree.name(g));
        return c.period() + "|" + (g == null ? "" : g);
    }

    private static void add(Map<String, BigDecimal[]> m, String key, int i, BigDecimal v) {
        BigDecimal[] a = m.computeIfAbsent(key, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
        if (v != null) a[i] = a[i].add(v);
    }

    private static BigDecimal total(List<CostRow> rows, Function<CostRow, BigDecimal> f) {
        return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ---- teaching ----

    private Teaching teaching(Set<Long> unitIds, User viewer) {
        RollUp rollUp;
        try {
            rollUp = teaching.rollUp(null, null, viewer, true);
        } catch (NoSuchElementException | IllegalArgumentException e) {
            return null; // no current semester set up yet
        }
        List<TeachingRow> rows = new ArrayList<>();
        for (RollUpRow r : rollUp.rows()) {
            if (unitIds != null && !unitIds.contains(r.departmentId())) continue;
            int available = r.staff() - r.unavailable();
            rows.add(new TeachingRow(r.departmentId(), r.departmentName(), r.facultyName(), r.staff(), r.unavailable(), r.offerings(),
                    r.unassignedOfferings(), r.totalHours(), r.totalNorm(), available > 0 ? round1(r.totalHours() / available) : null,
                    r.overloaded(), r.underloaded()));
        }
        int lecturers = rows.stream().mapToInt(TeachingRow::lecturers).sum();
        int available = lecturers - rows.stream().mapToInt(TeachingRow::unavailable).sum();
        double hours = round1(rows.stream().mapToDouble(TeachingRow::totalHours).sum());
        int norm = rows.stream().mapToInt(TeachingRow::totalNorm).sum();
        String semester = rollUp.semester() == null ? null : rollUp.semester().label();
        return new Teaching(semester, rows, lecturers, hours, norm, available > 0 ? round1(hours / available) : null);
    }

    // ---- helpers ----

    private static int upTo(TreeMap<YearMonth, Integer> m, YearMonth inclusive) {
        return m.headMap(inclusive, true).values().stream().mapToInt(Integer::intValue).sum();
    }

    private static int between(TreeMap<YearMonth, Integer> m, YearMonth from, YearMonth to) {
        if (from.isAfter(to)) return 0;
        return m.subMap(from, true, to, true).values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Leavers as a percentage of the average of opening and closing headcount, to one decimal place. */
    static Double rate(int leavers, int opening, int closing) {
        double average = (opening + closing) / 2.0;
        if (average <= 0) return null;
        return BigDecimal.valueOf(leavers * 100.0 / average).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static double round1(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static Map<String, Long> sum(List<MixCount> rows, Function<MixCount, String> key) {
        Map<String, Long> out = new HashMap<>();
        for (MixCount r : rows) out.merge(key.apply(r), r.count(), Long::sum);
        return out;
    }

    private static LinkedHashMap<String, Long> ordered(List<String> keys, Map<String, Long> counts) {
        LinkedHashMap<String, Long> out = new LinkedHashMap<>();
        for (String k : keys) out.put(k, counts.getOrDefault(k, 0L));
        return out;
    }

    static String label(String enumName) {
        String s = enumName.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The org chart, small enough to hold in memory: names, children and roll-up levels. */
    static final class UnitTree {
        final Map<Long, UnitRow> byId = new HashMap<>();
        final Map<Long, List<Long>> childrenOf = new HashMap<>();
        final List<Long> tops = new ArrayList<>();

        UnitTree(List<UnitRow> units) {
            for (UnitRow u : units) byId.put(u.id(), u);
            for (UnitRow u : units) {
                if (u.parentId() == null || !byId.containsKey(u.parentId())) tops.add(u.id());
                else childrenOf.computeIfAbsent(u.parentId(), k -> new ArrayList<>()).add(u.id());
            }
        }

        List<Long> children(Long id) { return childrenOf.getOrDefault(id, List.of()); }

        /** The unit and every unit below it, active or not (staff may still sit in a closed unit). */
        Set<Long> subtree(Long id) {
            Set<Long> out = new HashSet<>();
            Deque<Long> queue = new ArrayDeque<>(List.of(id));
            while (!queue.isEmpty()) {
                Long cur = queue.poll();
                if (out.add(cur)) queue.addAll(children(cur));
            }
            return out;
        }

        String name(Long id) {
            UnitRow u = id == null ? null : byId.get(id);
            return u == null ? UNASSIGNED : u.name();
        }

        /** When the whole org chart hangs under one unit (the university), roll up to the level below it. */
        Long singleTop() { return tops.size() == 1 ? tops.get(0) : null; }

        /** The unit just below {@code level} that contains {@code unitId}; {@code level} itself for staff posted there. */
        Long groupOf(Long unitId, Long level) {
            List<Long> chain = new ArrayList<>(); // unit up to its top
            Set<Long> seen = new HashSet<>();
            for (Long cur = unitId; cur != null && byId.containsKey(cur) && seen.add(cur); cur = byId.get(cur).parentId()) chain.add(cur);
            if (chain.isEmpty()) return unitId;
            if (level == null) return chain.get(chain.size() - 1);
            int at = chain.indexOf(level);
            if (at < 0) return chain.get(chain.size() - 1);
            return at == 0 ? level : chain.get(at - 1);
        }
    }
}
