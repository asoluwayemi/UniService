package com.uniservice.engagements.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.auth.service.RefreshTokenService;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.engagements.config.EngagementProperties;
import com.uniservice.engagements.dto.EngagementDtos.*;
import com.uniservice.engagements.entity.*;
import com.uniservice.engagements.repository.EngagementReminderRepository;
import com.uniservice.engagements.repository.EngagementRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Engagements of casual, fixed-term, visiting and consultant staff. The person is an ordinary staff record; each
 * engagement keeps its own dates, pay and funding, and the current one is copied onto the staff record (employment
 * type and contract dates) so tenure, ID cards and reports see it too. As the end date nears the unit head and HR are
 * reminded (60, 30 and 7 days ahead by default); the head can advise, and HR renews (a new engagement linked to the old
 * one) or lets it expire. An engagement that ends without renewal disables the person's access, as completing a
 * separation does; a later engagement for the same person restores it.
 */
@Service
@RequiredArgsConstructor
public class EngagementService {

    public static final String MANAGE = "ENGAGEMENT_MANAGE";
    static final String MANAGE_LINK = "/engagements/manage";
    static final String UNIT_LINK = "/my-unit-engagements";

    private final EngagementRepository engagements;
    private final EngagementReminderRepository reminders;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository orgUnits;
    private final UserRepository users;
    private final RefreshTokenService refreshTokens;
    private final NotificationService notifications;
    private final EngagementProperties props;
    private final Clock clock;

    // ---- HR: reading ----

    @Transactional(readOnly = true)
    public Options options() {
        List<StaffOption> staff = staffProfiles.findAll().stream()
                .filter(p -> p.getEmploymentType() != EmploymentType.FULL_TIME)
                .map(p -> new StaffOption(p.getId(), name(p), p.getStaffNumber(),
                        p.getEmploymentType() == null ? null : p.getEmploymentType().name(),
                        p.getOrgUnit() == null ? null : p.getOrgUnit().getName(),
                        p.getEmploymentStatus() == EmploymentStatus.SEPARATED))
                .sorted(Comparator.comparing(StaffOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<UnitOption> units = orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new Options(staff, units);
    }

    /** All engagements, newest end date first, optionally only those in one state (ACTIVE, UPCOMING, RENEWED, EXPIRED) or unit. */
    @Transactional(readOnly = true)
    public List<EngagementResponse> list(String state, Long orgUnitId) {
        List<Engagement> all = engagements.findAllByOrderByEndDateDescIdDesc();
        Map<Long, Long> successors = successors(all);
        return all.stream()
                .filter(e -> orgUnitId == null || e.getOrgUnit().getId().equals(orgUnitId))
                .map(e -> toResponse(e, successors.get(e.getId())))
                .filter(r -> state == null || state.isBlank() || r.state().equalsIgnoreCase(state))
                .toList();
    }

    @Transactional(readOnly = true)
    public EngagementResponse get(Long id) {
        return toResponse(find(id));
    }

    @Transactional(readOnly = true)
    public List<EngagementResponse> forStaff(Long staffProfileId) {
        StaffProfile p = staffProfiles.findById(staffProfileId).orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
        return engagements.findByStaffProfileOrderByStartDateDesc(p).stream().map(this::toResponse).toList();
    }

    // ---- HR: changes ----

    @Transactional
    public EngagementResponse create(EngagementInput in, User actor) {
        StaffProfile profile = staffProfiles.findById(in.staffProfileId())
                .orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
        requireNotSelf(profile, actor);
        requireTemporary(profile);
        checkDates(in.startDate(), in.endDate());
        requireNoOverlap(profile, in.startDate(), in.endDate(), Set.of());
        Engagement e = Engagement.builder().staffProfile(profile).engagementType(in.type()).orgUnit(unit(in.orgUnitId()))
                .roleTitle(in.roleTitle().trim()).startDate(in.startDate()).endDate(in.endDate()).payBasis(in.payBasis())
                .rate(in.rate()).fundingSource(in.fundingSource().trim()).costCentre(blankToNull(in.costCentre()))
                .notes(blankToNull(in.notes())).build();
        stamp(e, actor, true);
        if (e.getEndDate().isBefore(today())) {
            // Recording past work (for the pay schedule): it has already ended.
            e.setStatus(EngagementStatus.EXPIRED);
            e.setEndedAt(clock.instant());
        } else {
            reactivateIfNeeded(profile, actor);
        }
        e = engagements.save(e);
        syncProfile(profile, e, actor);
        if (e.getStatus() == EngagementStatus.ACTIVE) {
            notifyPerson(e, "You have been engaged as " + e.getRoleTitle() + " (" + e.getEngagementType().label().toLowerCase(Locale.ROOT)
                    + ") in " + e.getOrgUnit().getName() + " from " + e.getStartDate() + " to " + e.getEndDate() + ".");
        }
        return toResponse(e);
    }

    @Transactional
    public EngagementResponse update(Long id, EngagementInput in, User actor) {
        Engagement e = find(id);
        if (e.getStatus() != EngagementStatus.ACTIVE) {
            throw new IllegalArgumentException("Only an engagement still running can be changed; renew it instead.");
        }
        if (!e.getStaffProfile().getId().equals(in.staffProfileId())) {
            throw new IllegalArgumentException("An engagement cannot be moved to another person; create a new one.");
        }
        requireNotSelf(e.getStaffProfile(), actor);
        checkDates(in.startDate(), in.endDate());
        if (in.endDate().isBefore(today())) {
            throw new IllegalArgumentException("The end date cannot be in the past; let the engagement expire instead.");
        }
        requireNoOverlap(e.getStaffProfile(), in.startDate(), in.endDate(), Set.of(e.getId()));
        boolean endMoved = !in.endDate().equals(e.getEndDate());
        e.setEngagementType(in.type());
        e.setOrgUnit(unit(in.orgUnitId()));
        e.setRoleTitle(in.roleTitle().trim());
        e.setStartDate(in.startDate());
        e.setEndDate(in.endDate());
        e.setPayBasis(in.payBasis());
        e.setRate(in.rate());
        e.setFundingSource(in.fundingSource().trim());
        e.setCostCentre(blankToNull(in.costCentre()));
        e.setNotes(blankToNull(in.notes()));
        if (endMoved) {
            // A new end date gets its own reminders, and earlier advice no longer applies.
            reminders.deleteForEngagement(e);
            e.setHeadRecommendation(null);
            e.setHeadComment(null);
            e.setHeadRecommendedBy(null);
            e.setHeadRecommendedAt(null);
        }
        stamp(e, actor, false);
        e = engagements.save(e);
        syncProfile(e.getStaffProfile(), e, actor);
        return toResponse(e);
    }

    /**
     * Renews an engagement with a new one for the same person, starting by default the day after the old one ends.
     * A renewal that starts before the old end date cuts the old engagement short (new terms take over from then).
     */
    @Transactional
    public EngagementResponse renew(Long id, RenewInput in, User actor) {
        Engagement old = find(id);
        if (old.getStatus() == EngagementStatus.RENEWED || engagements.findByRenewedFrom(old).isPresent()) {
            throw new IllegalArgumentException("This engagement has already been renewed.");
        }
        StaffProfile profile = old.getStaffProfile();
        requireNotSelf(profile, actor);
        LocalDate start = in.startDate() == null ? old.getEndDate().plusDays(1) : in.startDate();
        if (!start.isAfter(old.getStartDate())) {
            throw new IllegalArgumentException("The renewal must start after the engagement it renews (" + old.getStartDate() + ").");
        }
        checkDates(start, in.endDate());
        if (in.endDate().isBefore(today())) {
            throw new IllegalArgumentException("The renewed engagement must end today or later.");
        }
        requireNoOverlap(profile, start, in.endDate(), Set.of(old.getId()));
        requireTemporary(profile);
        if (!start.isAfter(old.getEndDate())) old.setEndDate(start.minusDays(1));
        Engagement next = Engagement.builder().staffProfile(profile)
                .engagementType(in.type() == null ? old.getEngagementType() : in.type())
                .orgUnit(in.orgUnitId() == null ? old.getOrgUnit() : unit(in.orgUnitId()))
                .roleTitle(isBlank(in.roleTitle()) ? old.getRoleTitle() : in.roleTitle().trim())
                .startDate(start).endDate(in.endDate())
                .payBasis(in.payBasis() == null ? old.getPayBasis() : in.payBasis())
                .rate(in.rate() == null ? old.getRate() : in.rate())
                .fundingSource(isBlank(in.fundingSource()) ? old.getFundingSource() : in.fundingSource().trim())
                .costCentre(in.costCentre() == null ? old.getCostCentre() : blankToNull(in.costCentre()))
                .renewedFrom(old).notes(blankToNull(in.note())).build();
        stamp(next, actor, true);
        old.setStatus(EngagementStatus.RENEWED);
        old.setLetExpire(false);
        old.setDecisionNote(blankToNull(in.note()));
        old.setDecidedBy(actor.getUsername());
        old.setDecidedAt(clock.instant());
        if (old.getEndedAt() == null) old.setEndedAt(clock.instant());
        stamp(old, actor, false);
        engagements.save(old);
        reactivateIfNeeded(profile, actor);
        Engagement saved = engagements.save(next);
        syncProfile(profile, saved, actor);
        notifyPerson(saved, "Your engagement as " + saved.getRoleTitle() + " has been renewed from " + saved.getStartDate() + " to " + saved.getEndDate() + ".");
        headFor(saved).ifPresent(h -> notifications.notify(h, name(profile) + "'s engagement in " + saved.getOrgUnit().getName()
                + " has been renewed to " + saved.getEndDate() + ".", UNIT_LINK));
        return toResponse(saved);
    }

    /** HR decides not to renew: no more reminders, and the engagement ends on its end date. */
    @Transactional
    public EngagementResponse letExpire(Long id, LetExpireInput in, User actor) {
        Engagement e = find(id);
        if (e.getStatus() != EngagementStatus.ACTIVE) throw new IllegalArgumentException("This engagement has already ended.");
        requireNotSelf(e.getStaffProfile(), actor);
        e.setLetExpire(true);
        e.setDecisionNote(in == null ? null : blankToNull(in.note()));
        e.setDecidedBy(actor.getUsername());
        e.setDecidedAt(clock.instant());
        stamp(e, actor, false);
        e = engagements.save(e);
        notifyPerson(e, "Your engagement as " + e.getRoleTitle() + " ends on " + e.getEndDate() + " and will not be renewed.");
        String who = name(e.getStaffProfile());
        LocalDate end = e.getEndDate();
        headFor(e).ifPresent(h -> notifications.notify(h, "HR will let " + who + "'s engagement end on " + end + ".", UNIT_LINK));
        return toResponse(e);
    }

    /** Undoes a let-expire decision while the engagement is still running. */
    @Transactional
    public EngagementResponse reopenDecision(Long id, User actor) {
        Engagement e = find(id);
        if (e.getStatus() != EngagementStatus.ACTIVE || !e.isLetExpire()) {
            throw new IllegalArgumentException("There is no let-expire decision to undo.");
        }
        e.setLetExpire(false);
        e.setDecisionNote(null);
        e.setDecidedBy(null);
        e.setDecidedAt(null);
        stamp(e, actor, false);
        return toResponse(engagements.save(e));
    }

    // ---- unit head ----

    /** Running and upcoming engagements in the units the user heads (the nearest head up the tree, as elsewhere). */
    @Transactional(readOnly = true)
    public List<EngagementResponse> forHead(User user) {
        return engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE).stream()
                .filter(e -> isHead(e, user))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public EngagementResponse recommend(Long id, RecommendInput in, User user) {
        Engagement e = find(id);
        if (!isHead(e, user)) throw new AccessDeniedException("Only the head of the unit can advise on this engagement.");
        if (e.getStatus() != EngagementStatus.ACTIVE) throw new IllegalArgumentException("This engagement has already ended.");
        if (e.isLetExpire()) throw new IllegalArgumentException("HR has already decided to let this engagement expire.");
        if (in.recommendation() == HeadRecommendation.LET_EXPIRE && isBlank(in.comment())) {
            throw new IllegalArgumentException("Say briefly why the engagement should not be renewed.");
        }
        e.setHeadRecommendation(in.recommendation());
        e.setHeadComment(blankToNull(in.comment()));
        e.setHeadRecommendedBy(user.getUsername());
        e.setHeadRecommendedAt(clock.instant());
        stamp(e, user, false);
        e = engagements.save(e);
        String msg = user.getUsername() + " advises " + (in.recommendation() == HeadRecommendation.RENEW ? "renewing" : "not renewing")
                + " " + name(e.getStaffProfile()) + "'s engagement in " + e.getOrgUnit().getName() + " (ends " + e.getEndDate() + ").";
        hrUsers(e).forEach(hr -> notifications.notify(hr, msg, MANAGE_LINK));
        return toResponse(e);
    }

    // ---- Waiting for you ----

    /** Heads: engagements to advise on. HR: engagements ending soon that need a renew or let-expire decision. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        int window = maxReminderDays();
        List<Engagement> due = engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE).stream()
                .filter(e -> !e.isLetExpire() && !e.getEndDate().isAfter(today.plusDays(window)))
                .toList();
        List<PendingAction> out = new ArrayList<>();
        for (Engagement e : due) {
            if (e.getHeadRecommendation() == null && isHead(e, user)) {
                out.add(PendingAction.item("Engagements", "Advise on " + name(e.getStaffProfile()) + "'s engagement",
                        e.getRoleTitle() + ", " + e.getOrgUnit().getName() + ": ends " + e.getEndDate() + ". Renew or let it expire?",
                        UNIT_LINK, e.getEndDate(), today));
            }
        }
        if (authorities.contains(MANAGE)) {
            long toDecide = due.stream().filter(e -> !isPerson(e, user)).count();
            if (toDecide > 0) out.add(PendingAction.queue("Engagements", "Temporary engagements ending: renew or let expire", MANAGE_LINK, toDecide));
        }
        return out;
    }

    // ---- daily jobs ----

    /**
     * Sends the 60/30/7-day reminders (by default) to the unit head and HR for engagements without a decision. Each
     * reminder goes once; an engagement entered late gets only the most urgent reminder it has reached.
     */
    @Transactional
    public int sendReminders() {
        LocalDate today = today();
        List<Integer> days = props.getReminderDays().stream().filter(Objects::nonNull).filter(d -> d >= 0).distinct().sorted().toList();
        int sent = 0;
        for (Engagement e : engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)) {
            if (e.isLetExpire()) continue;
            long left = ChronoUnit.DAYS.between(today, e.getEndDate());
            if (left < 0) continue;
            Optional<Integer> reached = days.stream().filter(d -> left <= d).findFirst();
            if (reached.isEmpty() || reminders.wasSent(e, reached.get())) continue;
            for (int d : days) {
                if (d >= reached.get() && !reminders.wasSent(e, d)) {
                    reminders.save(EngagementReminder.builder().engagement(e).daysBefore(d).sentOn(today).build());
                }
            }
            String what = name(e.getStaffProfile()) + "'s " + e.getEngagementType().label().toLowerCase(Locale.ROOT) + " engagement ("
                    + e.getRoleTitle() + ", " + e.getOrgUnit().getName() + ") ends on " + e.getEndDate()
                    + " (" + left + (left == 1 ? " day" : " days") + ").";
            headFor(e).ifPresent(h -> notifications.notify(h, what + " Please advise HR whether to renew it.", UNIT_LINK));
            hrUsers(e).forEach(hr -> notifications.notify(hr, what + " Renew it or let it expire.", MANAGE_LINK));
            sent++;
        }
        return sent;
    }

    /**
     * Marks running engagements whose end date has passed as expired and, unless the person has another engagement
     * still to run, sets their staff record to separated and disables their login (as completing a separation does).
     */
    @Transactional
    public int expireEnded() {
        LocalDate today = today();
        int expired = 0;
        for (Engagement e : engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)) {
            if (!e.getEndDate().isBefore(today)) continue;
            e.setStatus(EngagementStatus.EXPIRED);
            e.setEndedAt(clock.instant());
            e.setUpdatedBy("system");
            e.setUpdatedAt(Instant.now());
            StaffProfile p = e.getStaffProfile();
            boolean continues = engagements.findByStaffProfileOrderByStartDateDesc(p).stream()
                    .anyMatch(o -> !o.getId().equals(e.getId()) && o.getStatus() == EngagementStatus.ACTIVE && !o.getEndDate().isBefore(today));
            boolean deactivated = false;
            if (props.isDeactivateOnExpiry() && !continues && p.getEmploymentType() != EmploymentType.FULL_TIME
                    && p.getEmploymentStatus() != EmploymentStatus.SEPARATED) {
                p.setEmploymentStatus(EmploymentStatus.SEPARATED);
                p.setUpdatedBy("system");
                p.setUpdatedAt(Instant.now());
                staffProfiles.save(p);
                User u = p.getUser();
                if (u != null) {
                    u.setEnabled(false);
                    users.save(u);
                    refreshTokens.revokeAll(u);
                }
                e.setAccessDeactivated(true);
                deactivated = true;
            }
            engagements.save(e);
            String msg = name(p) + "'s engagement as " + e.getRoleTitle() + " ended on " + e.getEndDate() + "."
                    + (deactivated ? " Their access to UniService has been disabled." : "");
            hrUsers(e).forEach(hr -> notifications.notify(hr, msg, MANAGE_LINK));
            expired++;
        }
        return expired;
    }

    // ---- rules ----

    /** The head of the engagement's unit, or of the nearest unit above with a head who is not the person engaged. */
    Optional<User> headFor(Engagement e) {
        User person = e.getStaffProfile().getUser();
        Long self = person == null ? null : person.getId();
        for (OrgUnit unit = e.getOrgUnit(); unit != null; unit = unit.getParent()) {
            User head = unit.getHead();
            if (head != null && !head.getId().equals(self)) return Optional.of(head);
        }
        return Optional.empty();
    }

    private boolean isHead(Engagement e, User user) {
        return headFor(e).map(h -> h.getId().equals(user.getId())).orElse(false);
    }

    private static boolean isPerson(Engagement e, User user) {
        User u = e.getStaffProfile().getUser();
        return u != null && u.getId().equals(user.getId());
    }

    private void checkDates(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) throw new IllegalArgumentException("The end date must be on or after the start date.");
        if (ChronoUnit.YEARS.between(start, end) >= 10) throw new IllegalArgumentException("An engagement can last at most ten years.");
    }

    private void requireTemporary(StaffProfile p) {
        if (p.getEmploymentType() == EmploymentType.FULL_TIME) {
            throw new IllegalArgumentException(name(p) + " is on a full-time appointment. Change the employment type on the staff record first if they are moving to temporary work.");
        }
        if (p.getEmploymentStatus() == EmploymentStatus.SEPARATED
                && engagements.findByStaffProfileOrderByStartDateDesc(p).stream().noneMatch(Engagement::isAccessDeactivated)) {
            throw new IllegalArgumentException(name(p) + " has left the university. Reinstate the staff record before engaging them again.");
        }
    }

    private void requireNoOverlap(StaffProfile p, LocalDate start, LocalDate end, Set<Long> ignore) {
        engagements.findByStaffProfileOrderByStartDateDesc(p).stream()
                .filter(o -> !ignore.contains(o.getId()))
                .filter(o -> !o.getStartDate().isAfter(end) && !o.getEndDate().isBefore(start))
                .findFirst()
                .ifPresent(o -> {
                    throw new IllegalArgumentException(name(p) + " already has an engagement from " + o.getStartDate() + " to " + o.getEndDate() + " that overlaps these dates.");
                });
    }

    private static void requireNotSelf(StaffProfile p, User actor) {
        if (p.getUser() != null && Objects.equals(p.getUser().getId(), actor.getId())) {
            throw new AccessDeniedException("Someone else in HR must manage your own engagement.");
        }
    }

    /** A person whose access an earlier engagement's expiry disabled gets it back with a new engagement. */
    private void reactivateIfNeeded(StaffProfile p, User actor) {
        if (p.getEmploymentStatus() != EmploymentStatus.SEPARATED) return;
        List<Engagement> disabledBy = engagements.findByStaffProfileOrderByStartDateDesc(p).stream().filter(Engagement::isAccessDeactivated).toList();
        if (disabledBy.isEmpty()) return;
        p.setEmploymentStatus(EmploymentStatus.ACTIVE);
        User u = p.getUser();
        if (u != null) {
            u.setEnabled(true);
            users.save(u);
        }
        disabledBy.forEach(o -> {
            o.setAccessDeactivated(false);
            stamp(o, actor, false);
            engagements.save(o);
        });
    }

    /** Copies the latest engagement onto the staff record, so the rest of the system sees the contract dates. */
    private void syncProfile(StaffProfile p, Engagement e, User actor) {
        boolean latest = engagements.findByStaffProfileOrderByStartDateDesc(p).stream()
                .noneMatch(o -> !o.getId().equals(e.getId()) && o.getStartDate().isAfter(e.getStartDate()));
        if (!latest) return;
        p.setEmploymentType(e.getEngagementType().employmentType());
        p.setContractStartDate(e.getStartDate());
        p.setContractEndDate(e.getEndDate());
        p.setUpdatedBy(actor.getUsername());
        p.setUpdatedAt(Instant.now());
        staffProfiles.save(p);
    }

    private List<User> hrUsers(Engagement e) {
        return users.findByRoles_NameAndEnabledTrue("HR_ADMIN").stream().filter(u -> !isPerson(e, u)).toList();
    }

    private int maxReminderDays() {
        return props.getReminderDays().stream().filter(Objects::nonNull).mapToInt(Integer::intValue).max().orElse(60);
    }

    // ---- mapping ----

    EngagementResponse toResponse(Engagement e) {
        return toResponse(e, engagements.findByRenewedFrom(e).map(Engagement::getId).orElse(null));
    }

    public EngagementResponse toResponse(Engagement e, Long renewedById) {
        LocalDate today = today();
        StaffProfile p = e.getStaffProfile();
        return new EngagementResponse(e.getId(), p.getId(), name(p), p.getStaffNumber(), e.getEngagementType(),
                e.getEngagementType().label(), e.getOrgUnit().getId(), e.getOrgUnit().getName(), e.getRoleTitle(),
                e.getStartDate(), e.getEndDate(), e.getPayBasis(), e.getRate(), e.getFundingSource(), e.getCostCentre(),
                e.getStatus(), state(e, today), ChronoUnit.DAYS.between(today, e.getEndDate()),
                e.getRenewedFrom() == null ? null : e.getRenewedFrom().getId(), renewedById, e.isLetExpire(),
                e.getDecisionNote(), e.getDecidedBy(), e.getDecidedAt(), e.getHeadRecommendation(), e.getHeadComment(),
                e.getHeadRecommendedBy(), e.getHeadRecommendedAt(), headFor(e).map(EngagementService::userName).orElse(null),
                e.isAccessDeactivated(), e.getNotes());
    }

    static String state(Engagement e, LocalDate today) {
        if (e.getStatus() == EngagementStatus.ACTIVE && e.getStartDate().isAfter(today)) return "UPCOMING";
        return e.getStatus().name();
    }

    public Map<Long, Long> successors(List<Engagement> all) {
        return all.stream().filter(e -> e.getRenewedFrom() != null)
                .collect(Collectors.toMap(e -> e.getRenewedFrom().getId(), Engagement::getId, (a, b) -> a));
    }

    // ---- helpers ----

    private Engagement find(Long id) {
        return engagements.findById(id).orElseThrow(() -> new NoSuchElementException("Engagement not found"));
    }

    private OrgUnit unit(Long id) {
        return orgUnits.findById(id).orElseThrow(() -> new NoSuchElementException("Unit not found"));
    }

    private void notifyPerson(Engagement e, String message) {
        User u = e.getStaffProfile().getUser();
        if (u != null && u.isEnabled()) notifications.notify(u, message, "/staff/me");
    }

    private void stamp(Engagement e, User actor, boolean created) {
        if (created) e.setCreatedBy(actor.getUsername());
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(Instant.now());
    }

    static String name(StaffProfile p) {
        String n = userName(p.getUser());
        return n == null || n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static String userName(User u) {
        if (u == null) return null;
        String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? u.getUsername() : n;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }
}
