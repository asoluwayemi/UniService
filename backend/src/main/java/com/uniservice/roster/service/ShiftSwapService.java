package com.uniservice.roster.service;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.entity.*;
import com.uniservice.roster.repository.RosterShiftRepository;
import com.uniservice.roster.repository.RosterStaffRepository;
import com.uniservice.roster.repository.ShiftSwapRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/**
 * Shift swaps: a staff member offers one of their upcoming shifts to a colleague, optionally taking one of the
 * colleague's in exchange. The colleague accepts or declines; then the head of the roster's unit approves (with the
 * clashes the swap would cause in front of them), and the shifts change hands.
 */
@Service
@RequiredArgsConstructor
public class ShiftSwapService {

    static final Set<SwapStatus> OPEN = EnumSet.of(SwapStatus.PENDING_COLLEAGUE, SwapStatus.PENDING_SUPERVISOR);
    /** Upcoming shifts within this many days are listed on the dashboard. */
    static final int DASHBOARD_DAYS = 2;

    private final ShiftSwapRepository swaps;
    private final RosterShiftRepository shifts;
    private final RosterStaffRepository unitStaff;
    private final StaffProfileRepository staffProfiles;
    private final NotificationService notifications;
    private final RosterSupport support;
    private final RosterService rosters;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyShifts mine(User user) {
        List<SwapView> list = staffProfiles.findByUser(user)
                .map(p -> swaps.findInvolving(p).stream().map(this::view).toList()).orElse(List.of());
        return rosters.mine(user, list);
    }

    /** Colleagues in the roster's unit the shift could go to, with their own upcoming shifts on the roster to swap for. */
    @Transactional(readOnly = true)
    public List<ColleagueOption> colleagues(Long shiftId, User user) {
        RosterShift mine = ownShift(shiftId, user);
        LocalDateTime now = LocalDateTime.now(clock);
        Map<Long, List<RosterShift>> theirs = new HashMap<>();
        shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(mine.getRoster()).stream()
                .filter(s -> s.getStartsAt().isAfter(now))
                .forEach(s -> theirs.computeIfAbsent(s.getStaffProfile().getId(), k -> new ArrayList<>()).add(s));
        List<ColleagueOption> out = new ArrayList<>();
        for (StaffProfile p : unitStaff.findInUnit(mine.getRoster().getOrgUnit(), RosterService.SERVING)) {
            if (p.getId().equals(mine.getStaffProfile().getId())) continue;
            List<ShiftView> views = theirs.getOrDefault(p.getId(), List.of()).stream().map(s -> RosterSupport.view(s, null)).toList();
            out.add(new ColleagueOption(p.getId(), RosterSupport.name(p), p.getStaffNumber(), views,
                    support.warningsIf(p, mine, Set.of(mine.getId()))));
        }
        return out;
    }

    @Transactional
    public SwapView request(Long shiftId, SwapInput in, User user) {
        RosterShift mine = ownShift(shiftId, user);
        StaffProfile me = mine.getStaffProfile();
        StaffProfile colleague = staffProfiles.findById(in.colleagueStaffProfileId())
                .orElseThrow(() -> new IllegalArgumentException("Colleague not found"));
        if (colleague.getId().equals(me.getId())) throw new IllegalArgumentException("Choose a colleague, not yourself");
        if (!RosterService.SERVING.contains(colleague.getEmploymentStatus())) {
            throw new IllegalArgumentException(RosterSupport.name(colleague) + " is not serving staff");
        }
        RosterShift theirs = null;
        if (in.colleagueShiftId() != null) {
            theirs = shifts.findById(in.colleagueShiftId()).orElseThrow(() -> new IllegalArgumentException("Shift not found"));
            if (!theirs.getStaffProfile().getId().equals(colleague.getId())) {
                throw new IllegalArgumentException("That shift is not " + RosterSupport.name(colleague) + "'s");
            }
            if (theirs.getRoster().getStatus() != RosterStatus.PUBLISHED || !theirs.getStartsAt().isAfter(LocalDateTime.now(clock))) {
                throw new IllegalArgumentException("You can only swap for one of their upcoming published shifts");
            }
        }
        List<RosterShift> involved = theirs == null ? List.of(mine) : List.of(mine, theirs);
        if (!swaps.findOpenFor(involved, OPEN).isEmpty()) {
            throw new IllegalArgumentException("A swap is already open for this shift. Wait for it to be settled or cancel it.");
        }
        ShiftSwap w = ShiftSwap.builder().shift(mine).colleagueShift(theirs).requester(me).colleague(colleague)
                .reason(in.reason().trim()).build();
        w.setCreatedBy(user.getUsername());
        w.setUpdatedBy(user.getUsername());
        ShiftSwap saved = swaps.save(w);
        notifications.notify(colleague.getUser(), RosterSupport.name(user) + " asks you to take their "
                + RosterSupport.describe(mine) + (theirs == null ? "" : " in exchange for your " + RosterSupport.describe(theirs)), "/my-shifts");
        return view(saved);
    }

    @Transactional
    public SwapView answer(Long id, SwapAnswer in, User user) {
        ShiftSwap w = find(id);
        if (!w.getColleague().getUser().getId().equals(user.getId())) throw new AccessDeniedException("This swap request is not addressed to you");
        if (w.getStatus() != SwapStatus.PENDING_COLLEAGUE) throw new IllegalArgumentException("This swap request has already been answered");
        checkStillValid(w);
        Instant now = Instant.now(clock);
        w.setColleagueComment(RosterSupport.blankToNull(in.comment()));
        w.setColleagueRespondedAt(now);
        w.setUpdatedBy(user.getUsername());
        w.setUpdatedAt(now);
        User requester = w.getRequester().getUser();
        if (in.accept()) {
            w.setStatus(SwapStatus.PENDING_SUPERVISOR);
            Optional<User> supervisor = supervisor(w);
            supervisor.ifPresent(head -> notifications.notify(head, RosterSupport.name(requester) + " and " + RosterSupport.name(user)
                    + " ask to swap the " + RosterSupport.describe(w.getShift()), "/rosters/swaps"));
            notifications.notify(requester, RosterSupport.name(user) + " accepted your swap for the "
                    + RosterSupport.describe(w.getShift()) + ". It now needs the supervisor's approval.", "/my-shifts");
        } else {
            w.setStatus(SwapStatus.DECLINED);
            notifications.notify(requester, RosterSupport.name(user) + " declined your swap for the "
                    + RosterSupport.describe(w.getShift()), "/my-shifts");
        }
        return view(swaps.save(w));
    }

    @Transactional
    public SwapView cancel(Long id, User user) {
        ShiftSwap w = find(id);
        if (!w.getRequester().getUser().getId().equals(user.getId())) throw new AccessDeniedException("Only the person who asked can cancel the swap");
        if (!OPEN.contains(w.getStatus())) throw new IllegalArgumentException("Only an open swap request can be cancelled");
        boolean colleagueKnew = w.getStatus() == SwapStatus.PENDING_SUPERVISOR || w.getStatus() == SwapStatus.PENDING_COLLEAGUE;
        w.setStatus(SwapStatus.CANCELLED);
        w.setUpdatedBy(user.getUsername());
        w.setUpdatedAt(Instant.now(clock));
        if (colleagueKnew) {
            notifications.notify(w.getColleague().getUser(), RosterSupport.name(user) + " cancelled the swap request for the "
                    + RosterSupport.describe(w.getShift()), "/my-shifts");
        }
        return view(swaps.save(w));
    }

    // ---- supervisor ----

    @Transactional(readOnly = true)
    public List<SwapView> awaitingDecision(User reviewer) {
        return swaps.findByStatusOrderByCreatedAtAscIdAsc(SwapStatus.PENDING_SUPERVISOR).stream()
                .filter(w -> canDecide(w, reviewer)).map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public long countAwaitingDecision(User reviewer) {
        return swaps.findByStatusOrderByCreatedAtAscIdAsc(SwapStatus.PENDING_SUPERVISOR).stream()
                .filter(w -> canDecide(w, reviewer)).count();
    }

    @Transactional
    public SwapView decide(Long id, SwapDecision in, User reviewer) {
        ShiftSwap w = find(id);
        if (!canDecide(w, reviewer)) throw new AccessDeniedException("Only the supervisor of the roster's unit can decide this swap");
        if (w.getStatus() != SwapStatus.PENDING_SUPERVISOR) throw new IllegalArgumentException("This swap is not waiting for a decision");
        String comment = RosterSupport.blankToNull(in.comment());
        if (!in.approve() && comment == null) throw new IllegalArgumentException("Give a reason for not approving the swap");
        checkStillValid(w);
        Instant now = Instant.now(clock);
        w.setDecidedBy(reviewer);
        w.setDecidedAt(now);
        w.setDecisionComment(comment);
        w.setUpdatedBy(reviewer.getUsername());
        w.setUpdatedAt(now);
        String what = "The swap of the " + RosterSupport.describe(w.getShift());
        if (in.approve()) {
            w.setStatus(SwapStatus.APPROVED);
            move(w.getShift(), w.getColleague(), reviewer, now);
            if (w.getColleagueShift() != null) move(w.getColleagueShift(), w.getRequester(), reviewer, now);
            what += " was approved. The roster has been updated.";
        } else {
            w.setStatus(SwapStatus.REJECTED);
            what += " was not approved: " + comment;
        }
        notifications.notify(w.getRequester().getUser(), what, "/my-shifts");
        notifications.notify(w.getColleague().getUser(), what, "/my-shifts");
        return view(swaps.save(w));
    }

    private void move(RosterShift s, StaffProfile to, User actor, Instant now) {
        s.setStaffProfile(to);
        s.setUpdatedBy(actor.getUsername());
        s.setUpdatedAt(now);
        shifts.save(s);
    }

    /** The unit head (see {@link RosterSupport#supervisorFor}) decides; with no head, any roster manager does. */
    boolean canDecide(ShiftSwap w, User reviewer) {
        if (w.getRequester().getUser().getId().equals(reviewer.getId()) || w.getColleague().getUser().getId().equals(reviewer.getId())) return false;
        return supervisor(w).map(head -> head.getId().equals(reviewer.getId()))
                .orElseGet(() -> RosterSupport.hasAuthority(reviewer, RosterSupport.MANAGE));
    }

    private Optional<User> supervisor(ShiftSwap w) {
        return support.supervisorFor(w.getShift().getRoster(), List.of(w.getRequester().getUser(), w.getColleague().getUser()));
    }

    /** The shifts must still be with the people who asked, and still ahead. */
    private void checkStillValid(ShiftSwap w) {
        LocalDateTime now = LocalDateTime.now(clock);
        RosterShift s = w.getShift();
        if (!s.getStaffProfile().getId().equals(w.getRequester().getId())) throw new IllegalArgumentException("The shift is no longer " + RosterSupport.name(w.getRequester()) + "'s");
        if (!s.getStartsAt().isAfter(now)) throw new IllegalArgumentException("The shift has already started");
        RosterShift c = w.getColleagueShift();
        if (c != null) {
            if (!c.getStaffProfile().getId().equals(w.getColleague().getId())) throw new IllegalArgumentException("The other shift is no longer " + RosterSupport.name(w.getColleague()) + "'s");
            if (!c.getStartsAt().isAfter(now)) throw new IllegalArgumentException("The other shift has already started");
        }
    }

    // ---- dashboard ----

    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = LocalDate.now(clock);
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(p -> {
            for (ShiftSwap w : swaps.findByColleagueAndStatus(p, SwapStatus.PENDING_COLLEAGUE)) {
                out.add(PendingAction.item("Rosters", "Answer a shift swap request from " + RosterSupport.name(w.getRequester()),
                        "They ask you to take their " + RosterSupport.describe(w.getShift()), "/my-shifts",
                        w.getShift().getShiftDate(), today));
            }
            List<RosterShift> next = rosters.upcomingFor(p, DASHBOARD_DAYS);
            if (!next.isEmpty()) {
                RosterShift s = next.get(0);
                String more = next.size() > 1 ? " (" + (next.size() - 1) + " more in the next " + DASHBOARD_DAYS + " days)" : "";
                out.add(PendingAction.item("Rosters", "Your next shift: " + RosterSupport.describe(s),
                        s.getRoster().getOrgUnit().getName() + more, "/my-shifts", null, today));
            }
        });
        long toDecide = countAwaitingDecision(user);
        if (toDecide > 0) out.add(PendingAction.queue("Rosters", "Shift swaps to approve", "/rosters/swaps", toDecide));
        return out;
    }

    // ---- helpers ----

    private RosterShift ownShift(Long shiftId, User user) {
        RosterShift s = shifts.findById(shiftId).orElseThrow(() -> new IllegalArgumentException("Shift not found"));
        if (!s.getStaffProfile().getUser().getId().equals(user.getId())) throw new AccessDeniedException("This shift is not yours");
        if (s.getRoster().getStatus() != RosterStatus.PUBLISHED) throw new IllegalArgumentException("This roster has not been published");
        if (!s.getStartsAt().isAfter(LocalDateTime.now(clock))) throw new IllegalArgumentException("This shift has already started");
        return s;
    }

    private ShiftSwap find(Long id) {
        return swaps.findById(id).orElseThrow(() -> new IllegalArgumentException("Swap request not found"));
    }

    SwapView view(ShiftSwap w) {
        List<String> warnings = List.of();
        if (OPEN.contains(w.getStatus())) {
            Set<Long> moving = new HashSet<>();
            moving.add(w.getShift().getId());
            if (w.getColleagueShift() != null) moving.add(w.getColleagueShift().getId());
            List<String> list = new ArrayList<>();
            support.warningsIf(w.getColleague(), w.getShift(), moving)
                    .forEach(x -> list.add(RosterSupport.name(w.getColleague()) + ": " + x));
            if (w.getColleagueShift() != null) {
                support.warningsIf(w.getRequester(), w.getColleagueShift(), moving)
                        .forEach(x -> list.add(RosterSupport.name(w.getRequester()) + ": " + x));
            }
            warnings = list;
        }
        String supervisorName = supervisor(w).map(RosterSupport::name).orElse(null);
        return new SwapView(w.getId(), w.getStatus(), RosterSupport.view(w.getShift(), null),
                w.getColleagueShift() == null ? null : RosterSupport.view(w.getColleagueShift(), null),
                w.getRequester().getId(), RosterSupport.name(w.getRequester()), w.getColleague().getId(),
                RosterSupport.name(w.getColleague()), w.getReason(), w.getColleagueComment(), w.getColleagueRespondedAt(),
                supervisorName, w.getDecidedBy() == null ? null : RosterSupport.name(w.getDecidedBy()), w.getDecisionComment(),
                w.getDecidedAt(), w.getCreatedAt(), warnings);
    }
}
