package com.uniservice.tenure.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.tenure.config.TenureProperties;
import com.uniservice.tenure.dto.TenureDtos.*;
import com.uniservice.tenure.entity.TenureEvent;
import com.uniservice.tenure.entity.TenureEventType;
import com.uniservice.tenure.repository.TenureEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Function;

/**
 * Probation and confirmation of appointment, contract end dates and retirement dates: what is coming up, the HR
 * decisions on it, and advance notices.
 */
@Service
@RequiredArgsConstructor
public class TenureService {

    private static final List<SeparationStatus> OPEN_EXIT = List.of(SeparationStatus.SUBMITTED, SeparationStatus.APPROVED);

    private final StaffProfileRepository staffProfiles;
    private final TenureEventRepository events;
    private final SeparationRequestRepository separations;
    private final UserRepository users;
    private final NotificationService notifications;
    private final TenureProperties props;
    private final Clock clock;

    // ---- rules ----

    /** A retirement date and the rule that set it. */
    public record Retirement(LocalDate date, String basis) {}

    /** A probation end date; estimated when HR has not recorded one and it is worked out from the hire date. */
    public record Probation(LocalDate endDate, boolean estimated) {}

    static boolean isPermanent(StaffProfile p) {
        return p.getEmploymentType() != EmploymentType.CONTRACT && p.getEmploymentType() != EmploymentType.ADJUNCT;
    }

    /** Professors (not associate or assistant professors) retire at the higher age. */
    static boolean isProfessor(String designation) {
        if (designation == null) return false;
        String d = designation.toLowerCase(Locale.ROOT);
        return d.contains("professor") && !d.contains("associate") && !d.contains("assistant");
    }

    LocalDate serviceStart(StaffProfile p) {
        return p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire();
    }

    /** The earlier of the retirement age and the maximum years of service. Contract and adjunct staff have none. */
    public Retirement retirement(StaffProfile p) {
        if (!isPermanent(p)) return null;
        boolean professor = isProfessor(p.getDesignation());
        int age = professor ? props.getProfessorRetirementAge() : props.getRetirementAge();
        LocalDate byAge = p.getDateOfBirth() == null ? null : p.getDateOfBirth().plusYears(age);
        LocalDate start = serviceStart(p);
        LocalDate byService = start == null ? null : start.plusYears(props.getMaxServiceYears());
        if (byAge == null && byService == null) return null;
        if (byService == null || (byAge != null && !byAge.isAfter(byService))) {
            return new Retirement(byAge, "Age " + age + (professor ? " (professor)" : ""));
        }
        return new Retirement(byService, props.getMaxServiceYears() + " years of service");
    }

    /**
     * The probation end still to be decided, or null when confirmed or not tracked. Staff hired recently without a
     * recorded probation get an estimate from the hire date; staff hired long ago are taken as confirmed before this
     * system was used.
     */
    public Probation probation(StaffProfile p) {
        if (p.getConfirmedOn() != null) return null;
        if (p.getProbationEndDate() != null) return new Probation(p.getProbationEndDate(), false);
        if (!isPermanent(p) || p.getDateOfHire() == null) return null;
        LocalDate estimate = p.getDateOfHire().plusMonths(props.getProbationMonths());
        if (estimate.isBefore(today().minusYears(1))) return null;
        return new Probation(estimate, true);
    }

    // ---- HR views ----

    @Transactional(readOnly = true)
    public TenureOverview overview(int horizonMonths) {
        int months = Math.max(1, Math.min(horizonMonths, 60));
        LocalDate cutoff = today().plusMonths(months);
        List<StaffProfile> staff = inService();
        return new TenureOverview(months, probationRows(staff, cutoff), contractRows(staff, cutoff),
                retirementRows(staff, cutoff));
    }

    @Transactional(readOnly = true)
    public TenureCounts counts() {
        List<StaffProfile> staff = inService();
        LocalDate today = today();
        long probation = probationRows(staff, today.plusDays(props.getProbationNoticeDays())).size();
        long contracts = contractRows(staff, today.plusDays(props.getContractNoticeDays())).size();
        long retirements = retirementRows(staff, today.plusMonths(props.getRetirementNoticeMonths())).stream()
                .filter(r -> !r.exitCaseOpen()).count();
        return new TenureCounts(probation, contracts, retirements);
    }

    @Transactional(readOnly = true)
    public TenureSummary forStaff(Long staffProfileId) {
        return summary(find(staffProfileId));
    }

    @Transactional(readOnly = true)
    public TenureSummary mine(User user) {
        return staffProfiles.findByUser(user).map(this::summary)
                .orElseThrow(() -> new NoSuchElementException("You do not have a staff record yet"));
    }

    // ---- HR decisions ----

    @Transactional
    public TenureSummary setProbation(Long staffProfileId, NewDateRequest request, User actor) {
        StaffProfile p = decidable(staffProfileId, actor);
        requireUnconfirmed(p);
        if (p.getDateOfHire() != null && !request.newDate().isAfter(p.getDateOfHire())) {
            throw new IllegalArgumentException("Probation must end after the hire date (" + p.getDateOfHire() + ").");
        }
        LocalDate before = p.getProbationEndDate();
        p.setProbationEndDate(request.newDate());
        record(p, TenureEventType.PROBATION_SET, before, request.newDate(), request.comment(), actor);
        return summary(staffProfiles.save(p));
    }

    @Transactional
    public TenureSummary extendProbation(Long staffProfileId, NewDateRequest request, User actor) {
        StaffProfile p = decidable(staffProfileId, actor);
        requireUnconfirmed(p);
        Probation current = probation(p);
        if (current == null) {
            throw new IllegalArgumentException("No probation is recorded for this staff member; set the probation end date first.");
        }
        if (!request.newDate().isAfter(current.endDate())) {
            throw new IllegalArgumentException("The new end date must be after the current one (" + current.endDate() + ").");
        }
        requireComment(request.comment(), "Give the reason for extending probation; the staff member will see it.");
        p.setProbationEndDate(request.newDate());
        record(p, TenureEventType.PROBATION_EXTENDED, current.endDate(), request.newDate(), request.comment(), actor);
        notifyStaff(p, "Your probation has been extended to " + request.newDate() + ". Reason: " + request.comment().trim());
        return summary(staffProfiles.save(p));
    }

    @Transactional
    public TenureSummary confirm(Long staffProfileId, ConfirmRequest request, User actor) {
        StaffProfile p = decidable(staffProfileId, actor);
        requireUnconfirmed(p);
        LocalDate date = request.effectiveDate();
        if (date.isAfter(today())) {
            throw new IllegalArgumentException("Confirmation cannot take effect in the future.");
        }
        if (p.getDateOfHire() != null && date.isBefore(p.getDateOfHire())) {
            throw new IllegalArgumentException("Confirmation cannot take effect before the hire date (" + p.getDateOfHire() + ").");
        }
        Probation current = probation(p);
        p.setConfirmedOn(date);
        record(p, TenureEventType.CONFIRMED, current == null ? null : current.endDate(), date, request.comment(), actor);
        notifyStaff(p, "Congratulations: your appointment has been confirmed with effect from " + date + ".");
        return summary(staffProfiles.save(p));
    }

    @Transactional
    public TenureSummary renewContract(Long staffProfileId, NewDateRequest request, User actor) {
        StaffProfile p = decidable(staffProfileId, actor);
        if (isPermanent(p) && p.getContractEndDate() == null) {
            throw new IllegalArgumentException("This staff member is on a permanent appointment, not a contract.");
        }
        LocalDate before = p.getContractEndDate();
        LocalDate floor = before == null || before.isBefore(today()) ? today() : before;
        if (!request.newDate().isAfter(floor)) {
            throw new IllegalArgumentException("The new contract end date must be after " + floor + ".");
        }
        p.setContractEndDate(request.newDate());
        record(p, TenureEventType.CONTRACT_RENEWED, before, request.newDate(), request.comment(), actor);
        notifyStaff(p, "Your contract has been renewed to " + request.newDate() + ".");
        return summary(staffProfiles.save(p));
    }

    // ---- advance notices ----

    /**
     * Tells staff about a coming retirement or contract end, once per date, and sends HR one summary of everything newly
     * coming up. Returns how many notices were recorded.
     */
    @Transactional
    public int sendNotices() {
        LocalDate today = today();
        int retirements = 0, contracts = 0, probations = 0;
        for (StaffProfile p : inService()) {
            Retirement r = retirement(p);
            if (r != null && !r.date().isBefore(today) && !r.date().isAfter(today.plusMonths(props.getRetirementNoticeMonths()))
                    && noticeOnce(p, TenureEventType.RETIREMENT_NOTICE, r.date())) {
                notifyStaff(p, "You are due to retire on " + r.date() + " (" + r.basis().toLowerCase(Locale.ROOT)
                        + "). HR will contact you about your pension and exit clearance. If this date looks wrong, "
                        + "check your date of birth and first appointment date with HR.");
                retirements++;
            }
            LocalDate end = p.getContractEndDate();
            if (end != null && !end.isBefore(today) && !end.isAfter(today.plusDays(props.getContractNoticeDays()))
                    && noticeOnce(p, TenureEventType.CONTRACT_NOTICE, end)) {
                notifyStaff(p, "Your contract ends on " + end + ". HR will let you know about renewal.");
                contracts++;
            }
            Probation pr = probation(p);
            if (pr != null && !pr.endDate().isAfter(today.plusDays(props.getProbationNoticeDays()))
                    && noticeOnce(p, TenureEventType.PROBATION_NOTICE, pr.endDate())) {
                probations++;
            }
        }
        int total = retirements + contracts + probations;
        if (total > 0) {
            List<String> parts = new ArrayList<>();
            if (probations > 0) parts.add(probations + " probation" + (probations == 1 ? "" : "s") + " ending");
            if (contracts > 0) parts.add(contracts + " contract" + (contracts == 1 ? "" : "s") + " ending");
            if (retirements > 0) parts.add(retirements + " retirement" + (retirements == 1 ? "" : "s") + " within "
                    + props.getRetirementNoticeMonths() + " months");
            String message = "Coming up: " + String.join(", ", parts) + ".";
            users.findByRoles_NameAndEnabledTrue("HR_ADMIN").forEach(hr -> notifications.notify(hr, message, "/tenure"));
        }
        return total;
    }

    private boolean noticeOnce(StaffProfile p, TenureEventType type, LocalDate date) {
        if (events.existsByStaffProfileAndEventTypeAndNewDate(p, type, date)) return false;
        events.save(TenureEvent.builder().staffProfile(p).eventType(type).newDate(date).recordedBy("system").build());
        return true;
    }

    // ---- rows ----

    private List<TenureRow> probationRows(List<StaffProfile> staff, LocalDate cutoff) {
        return rows(staff, cutoff, p -> {
            Probation pr = probation(p);
            return pr == null ? null : new Due(pr.endDate(), pr.estimated() ? "Estimated from hire date" : "Recorded", pr.estimated());
        }, false);
    }

    private List<TenureRow> contractRows(List<StaffProfile> staff, LocalDate cutoff) {
        return rows(staff, cutoff, p -> p.getContractEndDate() == null ? null
                : new Due(p.getContractEndDate(), p.getEmploymentType() == null ? "Contract" : label(p.getEmploymentType().name()), false), false);
    }

    private List<TenureRow> retirementRows(List<StaffProfile> staff, LocalDate cutoff) {
        return rows(staff, cutoff, p -> {
            Retirement r = retirement(p);
            return r == null ? null : new Due(r.date(), r.basis(), false);
        }, true);
    }

    private record Due(LocalDate date, String basis, boolean estimated) {}

    private List<TenureRow> rows(List<StaffProfile> staff, LocalDate cutoff, Function<StaffProfile, Due> due, boolean checkExit) {
        LocalDate today = today();
        return staff.stream()
                .map(p -> {
                    Due d = due.apply(p);
                    if (d == null || d.date().isAfter(cutoff)) return null;
                    boolean exit = checkExit && separations.existsByStaffProfileAndStatusIn(p, OPEN_EXIT);
                    return new TenureRow(p.getId(), name(p), p.getStaffNumber(), p.getDesignation(),
                            p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), d.date(), d.basis(),
                            ChronoUnit.DAYS.between(today, d.date()), d.date().isBefore(today), d.estimated(), exit);
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(TenureRow::dueDate))
                .toList();
    }

    // ---- helpers ----

    private TenureSummary summary(StaffProfile p) {
        Retirement r = retirement(p);
        Probation pr = probation(p);
        List<TenureEventResponse> history = events.findByStaffProfileOrderByCreatedAtDesc(p).stream()
                .map(e -> new TenureEventResponse(e.getId(), e.getEventType(), e.getEventType().label(),
                        e.getPreviousDate(), e.getNewDate(), e.getComment(), e.getRecordedBy(), e.getCreatedAt()))
                .toList();
        return new TenureSummary(p.getId(), p.getEmploymentType() == null ? null : p.getEmploymentType().name(),
                p.getDateOfHire(), serviceStart(p), pr == null ? p.getProbationEndDate() : pr.endDate(),
                pr != null && pr.estimated(), p.getConfirmedOn(), p.getContractEndDate(),
                r == null ? null : r.date(), r == null ? null : r.basis(), history);
    }

    private List<StaffProfile> inService() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    private StaffProfile find(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
    }

    /** HR decisions apply to staff still in service, and never to the decider's own record. */
    private StaffProfile decidable(Long id, User actor) {
        StaffProfile p = find(id);
        if (p.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This staff member has left the university.");
        }
        if (p.getUser() != null && Objects.equals(p.getUser().getId(), actor.getId())) {
            throw new AccessDeniedException("Someone else in HR must make decisions about your own appointment.");
        }
        return p;
    }

    private static void requireUnconfirmed(StaffProfile p) {
        if (p.getConfirmedOn() != null) {
            throw new IllegalArgumentException("This appointment was already confirmed on " + p.getConfirmedOn() + ".");
        }
    }

    private static void requireComment(String comment, String message) {
        if (comment == null || comment.isBlank()) throw new IllegalArgumentException(message);
    }

    private void record(StaffProfile p, TenureEventType type, LocalDate before, LocalDate after, String comment, User actor) {
        events.save(TenureEvent.builder().staffProfile(p).eventType(type).previousDate(before).newDate(after)
                .comment(comment == null || comment.isBlank() ? null : comment.trim()).recordedBy(actor.getUsername()).build());
    }

    private void notifyStaff(StaffProfile p, String message) {
        if (p.getUser() != null) notifications.notify(p.getUser(), message, "/staff/me");
    }

    private static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static String label(String enumName) {
        String s = enumName.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
