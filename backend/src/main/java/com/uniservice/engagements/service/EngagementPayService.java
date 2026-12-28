package com.uniservice.engagements.service;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.engagements.config.EngagementProperties;
import com.uniservice.engagements.dto.EngagementDtos.*;
import com.uniservice.engagements.entity.*;
import com.uniservice.engagements.repository.EngagementRepository;
import com.uniservice.engagements.repository.EngagementWorkRepository;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The monthly pay schedule for temporary engagements, the days or sessions worked behind it, and the reports.
 *
 * <p>Daily-paid engagements are paid for the days entered for the month, or, when nothing was entered, for the days
 * the person clocked in (attendance). Per-session engagements are paid for the sessions entered. Monthly engagements
 * are paid their monthly amount, pro rata for a month they start or end in.
 *
 * <p>Payroll pays from salary scales (grade level and step), so it has no way to pay a flat contract amount; these
 * engagements are therefore not fed into payroll runs, and this schedule is what Bursary pays from.
 */
@Service
@RequiredArgsConstructor
public class EngagementPayService {

    public static final String PAYROLL_NOTE = "Payroll pays from salary scales (grade level and step), so temporary engagements "
            + "are not added to payroll runs: pay them from this schedule. Anyone marked as also on payroll is already "
            + "paid there and must not be paid twice.";

    private static final String ENTERED = "ENTERED", ATTENDANCE = "ATTENDANCE", MISSING = "MISSING",
            FULL_MONTH = "FULL_MONTH", PRORATED = "PRORATED";

    private final EngagementRepository engagements;
    private final EngagementWorkRepository work;
    private final AttendanceRecordRepository attendance;
    private final EngagementService engagementService;
    private final EngagementProperties props;
    private final Clock clock;

    // ---- days / sessions worked ----

    @Transactional
    public ScheduleRow saveWork(WorkInput in, User actor) {
        YearMonth month = month(in.period());
        if (month.isAfter(YearMonth.now(clock))) throw new IllegalArgumentException("Work cannot be entered for a month that has not started.");
        Engagement e = engagements.findById(in.engagementId()).orElseThrow(() -> new NoSuchElementException("Engagement not found"));
        if (!e.getPayBasis().countsUnits()) {
            throw new IllegalArgumentException("This engagement is paid a monthly amount; days worked are not needed.");
        }
        long covered = daysCovered(e, month);
        if (covered == 0) throw new IllegalArgumentException("The engagement does not run in " + month + ".");
        if (e.getPayBasis() == PayBasis.DAILY && in.units().compareTo(BigDecimal.valueOf(covered)) > 0) {
            throw new IllegalArgumentException("The engagement covers only " + covered + " day(s) in " + month + ".");
        }
        EngagementWork w = work.findByEngagementAndPeriod(e, month.toString())
                .orElseGet(() -> {
                    EngagementWork n = EngagementWork.builder().engagement(e).period(month.toString()).build();
                    n.setCreatedBy(actor.getUsername());
                    return n;
                });
        w.setUnits(in.units().setScale(2, RoundingMode.HALF_UP));
        w.setNote(in.note() == null || in.note().isBlank() ? null : in.note().trim());
        w.setUpdatedBy(actor.getUsername());
        w.setUpdatedAt(Instant.now());
        w = work.save(w);
        return row(e, month, w, attendanceDays(e, month, attendance.findByWorkDateBetween(month.atDay(1), month.atEndOfMonth())));
    }

    /** Removes an entry, so a daily-paid engagement falls back to attendance. */
    @Transactional
    public void clearWork(Long engagementId, String period) {
        YearMonth month = month(period);
        Engagement e = engagements.findById(engagementId).orElseThrow(() -> new NoSuchElementException("Engagement not found"));
        work.findByEngagementAndPeriod(e, month.toString()).ifPresent(work::delete);
    }

    // ---- schedule ----

    @Transactional(readOnly = true)
    public Schedule schedule(String period) {
        YearMonth month = month(period);
        List<Engagement> running = engagements.overlapping(month.atDay(1), month.atEndOfMonth());
        Map<Long, EngagementWork> entries = work.findByPeriod(month.toString()).stream()
                .collect(Collectors.toMap(w -> w.getEngagement().getId(), Function.identity(), (a, b) -> a));
        List<AttendanceRecord> clocked = running.stream().anyMatch(e -> e.getPayBasis() == PayBasis.DAILY)
                ? attendance.findByWorkDateBetween(month.atDay(1), month.atEndOfMonth()) : List.of();
        List<ScheduleRow> rows = running.stream()
                .map(e -> row(e, month, entries.get(e.getId()), attendanceDays(e, month, clocked)))
                .sorted(Comparator.comparing(ScheduleRow::orgUnitName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(ScheduleRow::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        BigDecimal total = rows.stream().map(ScheduleRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int missing = (int) rows.stream().filter(r -> MISSING.equals(r.unitsSource())).count();
        return new Schedule(month.toString(), rows, total, missing, PAYROLL_NOTE);
    }

    public byte[] scheduleCsv(String period) {
        Schedule s = schedule(period);
        StringBuilder sb = new StringBuilder("Month,Staff number,Name,Unit,Type,Role,Pay basis,Rate,Days/sessions,Source,Amount,"
                + "Funding source,Cost centre,Bank,Account number,Note\n");
        for (ScheduleRow r : s.rows()) {
            sb.append(String.join(",", s.period(), csv(r.staffNumber()), csv(r.staffName()), csv(r.orgUnitName()),
                    csv(r.type().label()), csv(r.roleTitle()), csv(r.payBasis().label()), plain(r.rate()), plain(r.units()),
                    csv(sourceLabel(r.unitsSource())), plain(r.amount()), csv(r.fundingSource()), csv(r.costCentre()),
                    csv(r.bankName()), csv(r.bankAccountNumber()), csv(r.note()))).append('\n');
        }
        sb.append(s.period()).append(",,Total,,,,,,,,").append(plain(s.total())).append(",,,,,\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---- reports ----

    @Transactional(readOnly = true)
    public Report report(String costPeriod) {
        LocalDate today = LocalDate.now(clock);
        List<Engagement> all = engagements.findAllByOrderByEndDateDescIdDesc();
        Map<Long, Long> successors = engagementService.successors(all);
        List<Engagement> running = all.stream()
                .filter(e -> e.getStatus() == EngagementStatus.ACTIVE && !e.getStartDate().isAfter(today) && !e.getEndDate().isBefore(today))
                .toList();
        Map<String, Map<EngagementType, Long>> byUnit = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        running.forEach(e -> byUnit.computeIfAbsent(e.getOrgUnit().getName(), k -> new EnumMap<>(EngagementType.class))
                .merge(e.getEngagementType(), 1L, Long::sum));
        List<CountRow> counts = new ArrayList<>();
        byUnit.forEach((unit, types) -> types.forEach((t, n) -> counts.add(new CountRow(unit, t, t.label(), n))));

        int window = props.getExpiringWindowDays();
        List<EngagementResponse> expiring = all.stream()
                .filter(e -> e.getStatus() == EngagementStatus.ACTIVE && !e.getEndDate().isAfter(today.plusDays(window)))
                .sorted(Comparator.comparing(Engagement::getEndDate))
                .map(e -> engagementService.toResponse(e, successors.get(e.getId())))
                .toList();

        Schedule s = schedule(costPeriod == null || costPeriod.isBlank() ? YearMonth.now(clock).toString() : costPeriod);
        return new Report(today, counts, running.size(), expiring, window, s.period(),
                cost(s.rows(), ScheduleRow::orgUnitName), cost(s.rows(), r -> r.fundingSource() + (r.costCentre() == null ? "" : " (" + r.costCentre() + ")")),
                s.total());
    }

    private static List<CostRow> cost(List<ScheduleRow> rows, Function<ScheduleRow, String> key) {
        Map<String, List<ScheduleRow>> groups = rows.stream().collect(Collectors.groupingBy(key, () -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER), Collectors.toList()));
        return groups.entrySet().stream()
                .map(g -> new CostRow(g.getKey(), g.getValue().size(), g.getValue().stream().map(ScheduleRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add)))
                .toList();
    }

    // ---- rules ----

    /** What one engagement earns in one month. */
    ScheduleRow row(Engagement e, YearMonth month, EngagementWork entry, long attendanceDays) {
        BigDecimal units;
        String source;
        BigDecimal amount;
        long covered = daysCovered(e, month);
        if (e.getPayBasis() == PayBasis.MONTHLY) {
            units = BigDecimal.valueOf(covered);
            source = covered >= month.lengthOfMonth() ? FULL_MONTH : PRORATED;
            amount = e.getRate().multiply(BigDecimal.valueOf(covered)).divide(BigDecimal.valueOf(month.lengthOfMonth()), 2, RoundingMode.HALF_UP);
        } else {
            if (entry != null) {
                units = entry.getUnits();
                source = ENTERED;
            } else if (e.getPayBasis() == PayBasis.DAILY && attendanceDays > 0) {
                units = BigDecimal.valueOf(attendanceDays);
                source = ATTENDANCE;
            } else {
                units = BigDecimal.ZERO;
                source = MISSING;
            }
            amount = e.getRate().multiply(units).setScale(2, RoundingMode.HALF_UP);
        }
        StaffProfile p = e.getStaffProfile();
        List<String> notes = new ArrayList<>();
        if (entry != null && entry.getNote() != null) notes.add(entry.getNote());
        if (p.getGradeLevel() != null && p.getGradeStep() != null) {
            notes.add("Also on payroll (grade " + p.getGradeLevel() + " step " + p.getGradeStep() + "): check before paying twice");
        }
        return new ScheduleRow(e.getId(), EngagementService.name(p), p.getStaffNumber(), e.getOrgUnit().getName(),
                e.getEngagementType(), e.getRoleTitle(), e.getPayBasis(), e.getRate(), units.setScale(2, RoundingMode.HALF_UP),
                source, amount, e.getFundingSource(), e.getCostCentre(), p.getBankName(), p.getBankAccountNumber(),
                notes.isEmpty() ? null : String.join("; ", notes));
    }

    /** Calendar days of the month the engagement covers. */
    static long daysCovered(Engagement e, YearMonth month) {
        LocalDate from = max(e.getStartDate(), month.atDay(1));
        LocalDate to = min(e.getEndDate(), month.atEndOfMonth());
        return to.isBefore(from) ? 0 : ChronoUnit.DAYS.between(from, to) + 1;
    }

    /** Distinct days within the engagement and month on which the person clocked in. */
    static long attendanceDays(Engagement e, YearMonth month, List<AttendanceRecord> records) {
        if (e.getPayBasis() != PayBasis.DAILY) return 0;
        LocalDate from = max(e.getStartDate(), month.atDay(1));
        LocalDate to = min(e.getEndDate(), month.atEndOfMonth());
        Long staffId = e.getStaffProfile().getId();
        return records.stream()
                .filter(r -> r.getStaffProfile() != null && Objects.equals(r.getStaffProfile().getId(), staffId))
                .map(AttendanceRecord::getWorkDate)
                .filter(d -> !d.isBefore(from) && !d.isAfter(to))
                .distinct().count();
    }

    private static YearMonth month(String period) {
        try {
            return YearMonth.parse(period);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new IllegalArgumentException("Give the month as YYYY-MM.");
        }
    }

    private static String sourceLabel(String source) {
        return switch (source) {
            case ENTERED -> "Entered";
            case ATTENDANCE -> "From attendance";
            case MISSING -> "Not entered";
            case FULL_MONTH -> "Full month";
            case PRORATED -> "Part month (pro rata)";
            default -> source;
        };
    }

    private static LocalDate max(LocalDate a, LocalDate b) { return a.isAfter(b) ? a : b; }

    private static LocalDate min(LocalDate a, LocalDate b) { return a.isBefore(b) ? a : b; }

    private static String csv(String s) {
        if (s == null) return "";
        String v = !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
        return v.contains(",") || v.contains("\"") || v.contains("\n") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
