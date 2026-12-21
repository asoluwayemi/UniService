package com.uniservice.awards.service;

import com.uniservice.auth.entity.User;
import com.uniservice.awards.dto.AwardDtos.*;
import com.uniservice.awards.entity.AwardType;
import com.uniservice.awards.entity.LongServiceAward;
import com.uniservice.awards.entity.ServiceMilestone;
import com.uniservice.awards.repository.LongServiceAwardRepository;
import com.uniservice.awards.repository.ServiceMilestoneRepository;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Long service: how long each member of staff has served (from first appointment, else date of hire), who reaches a
 * celebrated milestone in a year, and the award presented at each milestone, at most one per person per milestone.
 */
@Service
@RequiredArgsConstructor
public class LongServiceService {

    static final int UPCOMING_DAYS = 90;
    static final int MIN_YEARS = 1;
    static final int MAX_YEARS = 60;
    /** Milestones reached this many days ago or less and still without an award show in HR's "Waiting for you". */
    static final int OVERDUE_WINDOW_DAYS = 365;

    private final LongServiceAwardRepository awards;
    private final ServiceMilestoneRepository milestones;
    private final StaffProfileRepository staffProfiles;
    private final BrandingService branding;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- calculation ----

    /** When service is counted from: the date of first appointment, or the date of hire when that is not recorded. */
    public static LocalDate serviceStart(StaffProfile s) {
        return s.getDateOfFirstAppointment() != null ? s.getDateOfFirstAppointment() : s.getDateOfHire();
    }

    /** Completed whole years of service on a day; 0 before the start date. */
    public static int yearsOfService(LocalDate start, LocalDate on) {
        if (start == null || on == null || on.isBefore(start)) return 0;
        return Period.between(start, on).getYears();
    }

    /** The day a person completes {@code years} years of service (29 February starts count from 28 February). */
    public static LocalDate milestoneDate(LocalDate start, int years) {
        return start.plusYears(years);
    }

    // ---- milestones ----

    @Transactional(readOnly = true)
    public Milestones milestones() {
        return new Milestones(milestoneYears());
    }

    @Transactional
    public Milestones updateMilestones(List<Integer> years) {
        if (years == null || years.isEmpty()) throw new IllegalArgumentException("Keep at least one milestone");
        TreeSet<Integer> wanted = new TreeSet<>();
        for (Integer y : years) {
            if (y == null || y < MIN_YEARS || y > MAX_YEARS) {
                throw new IllegalArgumentException("A milestone must be between " + MIN_YEARS + " and " + MAX_YEARS + " years");
            }
            wanted.add(y);
        }
        List<ServiceMilestone> current = milestones.findAllByOrderByYearsAsc();
        Set<Integer> have = new HashSet<>();
        for (ServiceMilestone m : current) {
            if (wanted.contains(m.getYears())) have.add(m.getYears());
            else milestones.delete(m);
        }
        for (Integer y : wanted) {
            if (!have.contains(y)) milestones.save(ServiceMilestone.builder().years(y).build());
        }
        return new Milestones(new ArrayList<>(wanted));
    }

    // ---- HR views ----

    /** Everyone serving who completes a milestone during {@code year}, soonest first. */
    @Transactional(readOnly = true)
    public List<DueMilestone> due(int year) {
        List<Integer> ms = milestoneYears();
        Map<String, Long> awarded = awardIndex();
        LocalDate today = today();
        List<DueMilestone> out = new ArrayList<>();
        for (StaffProfile s : serving()) {
            LocalDate start = serviceStart(s);
            if (start == null) continue;
            for (int m : ms) {
                LocalDate date = milestoneDate(start, m);
                if (date.getYear() != year) continue;
                out.add(new DueMilestone(s.getId(), staffName(s), s.getStaffNumber(), s.getDesignation(), unit(s), start,
                        m, date, !date.isAfter(today), awarded.get(key(s.getId(), m))));
            }
        }
        out.sort(Comparator.comparing(DueMilestone::milestoneDate).thenComparing(DueMilestone::staffName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** Every service anniversary in the next {@value #UPCOMING_DAYS} days, milestone or not. */
    @Transactional(readOnly = true)
    public List<Anniversary> upcoming() {
        Set<Integer> ms = new HashSet<>(milestoneYears());
        Map<String, Long> awarded = awardIndex();
        LocalDate today = today();
        LocalDate horizon = today.plusDays(UPCOMING_DAYS);
        List<Anniversary> out = new ArrayList<>();
        for (StaffProfile s : serving()) {
            LocalDate start = serviceStart(s);
            if (start == null || start.isAfter(today)) continue;
            int done = yearsOfService(start, today);
            // An anniversary falling today counts as upcoming.
            int next = done > 0 && milestoneDate(start, done).isEqual(today) ? done : done + 1;
            LocalDate date = milestoneDate(start, next);
            if (date.isBefore(today) || date.isAfter(horizon)) continue;
            out.add(new Anniversary(s.getId(), staffName(s), s.getStaffNumber(), unit(s), next, date,
                    ChronoUnit.DAYS.between(today, date), ms.contains(next), awarded.get(key(s.getId(), next))));
        }
        out.sort(Comparator.comparing(Anniversary::date).thenComparing(Anniversary::staffName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        LocalDate today = today();
        Map<Long, List<Integer>> awardedBy = new HashMap<>();
        for (Object[] k : awards.awardKeys()) {
            awardedBy.computeIfAbsent((Long) k[0], x -> new ArrayList<>()).add((Integer) k[1]);
        }
        return serving().stream()
                .filter(s -> serviceStart(s) != null)
                .map(s -> new StaffOption(s.getId(), staffName(s), s.getStaffNumber(), unit(s), serviceStart(s),
                        yearsOfService(serviceStart(s), today),
                        awardedBy.getOrDefault(s.getId(), List.of()).stream().sorted().toList()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AwardResponse> list(Integer year) {
        List<LongServiceAward> found = year == null ? awards.findTop300ByOrderByDatePresentedDescIdDesc()
                : awards.findByDatePresentedBetweenOrderByDatePresentedDescIdDesc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        return found.stream().map(LongServiceService::toResponse).toList();
    }

    /** Milestones reached in the past year by people still serving that have no award yet. */
    @Transactional(readOnly = true)
    public long countDueWithoutAward() {
        LocalDate today = today();
        LocalDate from = today.minusDays(OVERDUE_WINDOW_DAYS);
        List<Integer> ms = milestoneYears();
        Map<String, Long> awarded = awardIndex();
        long count = 0;
        for (StaffProfile s : serving()) {
            LocalDate start = serviceStart(s);
            if (start == null) continue;
            for (int m : ms) {
                LocalDate date = milestoneDate(start, m);
                if (!date.isAfter(today) && !date.isBefore(from) && !awarded.containsKey(key(s.getId(), m))) count++;
            }
        }
        return count;
    }

    @Transactional
    public AwardResponse record(RecordRequest req, User user) {
        StaffProfile staff = staffProfiles.findById(req.staffProfileId())
                .orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        LocalDate start = serviceStart(staff);
        if (start == null) throw new IllegalArgumentException("This person has no date of first appointment or hire on record");
        int years = req.milestoneYears();
        if (!milestoneYears().contains(years)) throw new IllegalArgumentException(years + " years is not a long-service milestone");
        if (awards.existsByStaffProfileAndMilestoneYears(staff, years)) {
            throw new IllegalArgumentException(staffName(staff) + " already has an award for " + years + " years of service");
        }
        LocalDate milestoneDate = milestoneDate(start, years);
        if (milestoneDate.getYear() > req.datePresented().getYear()) {
            throw new IllegalArgumentException(staffName(staff) + " completes " + years + " years on " + milestoneDate
                    + "; the award can be presented from that year");
        }
        if (req.datePresented().isAfter(today().plusYears(1))) {
            throw new IllegalArgumentException("The date presented is too far in the future");
        }
        BigDecimal amount = req.cashAmount();
        if (req.awardType() == AwardType.CASH_GIFT) {
            if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Enter the amount of the cash gift");
        } else {
            amount = null;
        }
        LongServiceAward award = awards.save(LongServiceAward.builder()
                .staffProfile(staff)
                .milestoneYears(years)
                .serviceStartDate(start)
                .milestoneDate(milestoneDate)
                .datePresented(req.datePresented())
                .awardType(req.awardType())
                .description(blankToNull(req.description()))
                .cashAmount(amount)
                .ceremonyName(blankToNull(req.ceremonyName()))
                .notes(blankToNull(req.notes()))
                .signatoryName(req.signatoryName().trim())
                .signatoryTitle(req.signatoryTitle().trim())
                .recordedBy(displayName(user))
                .build());
        if (!Boolean.FALSE.equals(req.notifyStaff()) && staff.getUser() != null) {
            notifications.notify(staff.getUser(), "Congratulations on " + years
                    + " years of service! HR has recorded your long-service award.", "/my-service");
        }
        return toResponse(award);
    }

    @Transactional
    public void delete(Long id) {
        awards.delete(find(id));
    }

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyService mine(User user) {
        StaffProfile me = staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
        List<AwardResponse> mine = awards.findByStaffProfileOrderByMilestoneYearsAsc(me).stream().map(LongServiceService::toResponse).toList();
        LocalDate start = serviceStart(me);
        if (start == null) return new MyService(null, null, null, null, null, null, mine);
        LocalDate today = today();
        Period served = start.isAfter(today) ? Period.ZERO : Period.between(start, today);
        Integer nextYears = null;
        LocalDate nextDate = null;
        for (int m : milestoneYears()) {
            LocalDate d = milestoneDate(start, m);
            if (d.isAfter(today)) { nextYears = m; nextDate = d; break; }
        }
        String source = me.getDateOfFirstAppointment() != null ? "FIRST_APPOINTMENT" : "HIRE";
        return new MyService(start, source, served.getYears(), served.getMonths(), nextYears, nextDate, mine);
    }

    // ---- certificate ----

    public record NamedPdf(String fileName, byte[] bytes) {}

    /** The certificate; staff may download only their own, HR any (checked by the caller with {@code hr}). */
    @Transactional(readOnly = true)
    public NamedPdf certificate(Long id, User user, boolean hr) {
        LongServiceAward award = find(id);
        if (!hr) {
            StaffProfile me = staffProfiles.findByUser(user).orElseThrow(() -> new AccessDeniedException("This award is not yours"));
            if (!award.getStaffProfile().getId().equals(me.getId())) throw new AccessDeniedException("This award is not yours");
        }
        byte[] logo = null;
        try {
            var l = branding.logo();
            if ("image/png".equals(l.contentType()) || "image/jpeg".equals(l.contentType())) logo = l.bytes();
        } catch (NoSuchElementException ignored) {
            // no logo uploaded
        }
        StaffProfile s = award.getStaffProfile();
        byte[] bytes = CertificatePdf.render(award, staffName(s), s.getDesignation(), unit(s), branding.branding(), logo);
        String name = "Long-service-" + award.getMilestoneYears() + "-years-" + s.getStaffNumber().replaceAll("[^A-Za-z0-9]+", "-") + ".pdf";
        return new NamedPdf(name, bytes);
    }

    public int currentYear() { return today().getYear(); }

    // ---- helpers ----

    private List<Integer> milestoneYears() {
        return milestones.findAllByOrderByYearsAsc().stream().map(ServiceMilestone::getYears).toList();
    }

    private List<StaffProfile> serving() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    private Map<String, Long> awardIndex() {
        Map<String, Long> out = new HashMap<>();
        for (Object[] k : awards.awardKeys()) out.put(key((Long) k[0], (Integer) k[1]), (Long) k[2]);
        return out;
    }

    private static String key(Long staffId, int years) { return staffId + ":" + years; }

    private LongServiceAward find(Long id) {
        return awards.findById(id).orElseThrow(() -> new NoSuchElementException("Award not found"));
    }

    static AwardResponse toResponse(LongServiceAward a) {
        StaffProfile s = a.getStaffProfile();
        return new AwardResponse(a.getId(), s.getId(), staffName(s), s.getStaffNumber(), s.getDesignation(), unit(s),
                a.getMilestoneYears(), a.getServiceStartDate(), a.getMilestoneDate(), a.getDatePresented(), a.getAwardType(),
                a.getDescription(), a.getCashAmount(), a.getCeremonyName(), a.getNotes(), a.getSignatoryName(),
                a.getSignatoryTitle(), a.getRecordedBy());
    }

    private static String unit(StaffProfile s) { return s.getOrgUnit() == null ? null : s.getOrgUnit().getName(); }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private LocalDate today() { return LocalDate.now(clock); }
}
