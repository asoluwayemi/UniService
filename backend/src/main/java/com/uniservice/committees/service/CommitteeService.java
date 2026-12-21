package com.uniservice.committees.service;

import com.uniservice.auth.entity.User;
import com.uniservice.committees.dto.CommitteeDtos.*;
import com.uniservice.committees.entity.*;
import com.uniservice.committees.repository.*;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Committees and boards, their members, meetings and action items.
 *
 * <p>{@code manager} means the caller holds COMMITTEE_MANAGE with a verified HR session. A committee's own secretary
 * may run that committee's meetings (agenda, minutes, attendance, action items) without it. Meetings, and above all
 * minutes, are only shown to current members, the secretary and managers.
 */
@Service
@RequiredArgsConstructor
public class CommitteeService {

    public static final int TERM_ENDING_DAYS = 60;
    static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm");

    private final CommitteeRepository committees;
    private final CommitteeMemberRepository members;
    private final CommitteeMeetingRepository meetings;
    private final CommitteeAttendanceRepository attendance;
    private final CommitteeActionItemRepository actions;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository orgUnits;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- managers: register ----

    @Transactional(readOnly = true)
    public List<CommitteeSummary> list() {
        LocalDate today = today();
        LocalDateTime now = now();
        return committees.findAllByOrderByNameAsc().stream().map(c -> {
            List<CommitteeMember> current = currentMembers(c, today);
            int ending = (int) current.stream().filter(m -> endingSoon(m, today)).count();
            LocalDateTime next = meetings.findByCommitteeOrderByStartsAtDesc(c).stream()
                    .filter(m -> m.getStatus() == MeetingStatus.SCHEDULED && !m.getStartsAt().isBefore(now))
                    .map(CommitteeMeeting::getStartsAt).min(Comparator.naturalOrder()).orElse(null);
            return new CommitteeSummary(c.getId(), c.getName(), c.getType(), unitName(c), nameOf(c.getSecretary()),
                    c.getStatus(), c.getDissolvedOn(), current.size(), ending, next);
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), nameOf(s), s.getStaffNumber(),
                        s.getOrgUnit() == null ? null : s.getOrgUnit().getName()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public CommitteeDetail create(CommitteeRequest req, User user) {
        Committee c = new Committee();
        apply(c, req);
        c = committees.save(c);
        return detail(c.getId(), user, true);
    }

    @Transactional
    public CommitteeDetail update(Long id, CommitteeRequest req, User user) {
        Committee c = find(id);
        requireActive(c);
        apply(c, req);
        return detail(id, user, true);
    }

    /** Dissolves a committee: its current memberships end today and scheduled meetings are cancelled. */
    @Transactional
    public CommitteeDetail dissolve(Long id, User user) {
        Committee c = find(id);
        requireActive(c);
        LocalDate today = today();
        c.setStatus(CommitteeStatus.DISSOLVED);
        c.setDissolvedOn(today);
        for (CommitteeMember m : currentMembers(c, today)) m.setEndedOn(today);
        for (CommitteeMeeting m : meetings.findByCommitteeOrderByStartsAtDesc(c)) {
            if (m.getStatus() == MeetingStatus.SCHEDULED && m.getStartsAt().isAfter(now())) m.setStatus(MeetingStatus.CANCELLED);
        }
        return detail(id, user, true);
    }

    private void apply(Committee c, CommitteeRequest req) {
        OrgUnit unit = req.orgUnitId() == null ? null : orgUnits.findById(req.orgUnitId())
                .orElseThrow(() -> new IllegalArgumentException("The chosen unit no longer exists"));
        StaffProfile secretary = req.secretaryId() == null ? null : staff(req.secretaryId());
        c.setName(req.name().trim());
        c.setType(req.type());
        c.setOrgUnit(unit);
        c.setTermsOfReference(blankToNull(req.termsOfReference()));
        c.setSecretary(secretary);
    }

    // ---- managers: members ----

    @Transactional
    public CommitteeDetail addMember(Long committeeId, MemberRequest req, User user) {
        Committee c = find(committeeId);
        requireActive(c);
        StaffProfile s = staff(req.staffId());
        checkTerm(req);
        LocalDate today = today();
        boolean overlaps = members.findByCommitteeOrderByTermStartAsc(c).stream()
                .anyMatch(m -> m.getStaffProfile().getId().equals(s.getId()) && m.getEndedOn() == null
                        && (m.getTermEnd() == null || !m.getTermEnd().isBefore(req.termStart()))
                        && (req.termEnd() == null || !m.getTermStart().isAfter(req.termEnd())));
        if (overlaps) throw new IllegalArgumentException(nameOf(s) + " already has a seat on this committee for that period");
        members.save(CommitteeMember.builder().committee(c).staffProfile(s).role(req.role())
                .basis(req.basis()).termStart(req.termStart()).termEnd(req.termEnd()).build());
        boolean pastSeat = req.termEnd() != null && req.termEnd().isBefore(today);
        if (!pastSeat && s.getUser() != null && s.getUser().isEnabled()) {
            notifications.notify(s.getUser(), "You have been added to " + c.getName() + " as " + label(req.role().name()),
                    link(c));
        }
        return detail(committeeId, user, true);
    }

    @Transactional
    public CommitteeDetail updateMember(Long memberId, MemberRequest req, User user) {
        CommitteeMember m = member(memberId);
        requireActive(m.getCommittee());
        if (!m.getStaffProfile().getId().equals(req.staffId())) {
            throw new IllegalArgumentException("A seat cannot be moved to someone else; end it and add the new member");
        }
        checkTerm(req);
        m.setRole(req.role());
        m.setBasis(req.basis());
        m.setTermStart(req.termStart());
        m.setTermEnd(req.termEnd());
        return detail(m.getCommittee().getId(), user, true);
    }

    /** Ends a seat today (resigned, left the office that gave the seat, or removed). */
    @Transactional
    public CommitteeDetail endMember(Long memberId, User user) {
        CommitteeMember m = member(memberId);
        if (m.getEndedOn() != null) throw new IllegalArgumentException("This membership has already ended");
        m.setEndedOn(today());
        return detail(m.getCommittee().getId(), user, true);
    }

    private static void checkTerm(MemberRequest req) {
        if (req.termEnd() != null && req.termEnd().isBefore(req.termStart())) {
            throw new IllegalArgumentException("The term cannot end before it starts");
        }
    }

    /** Current seats on active committees whose term runs out within {@value #TERM_ENDING_DAYS} days. */
    @Transactional(readOnly = true)
    public List<TermEnding> termsEnding() {
        LocalDate today = today();
        return members.findByEndedOnIsNullAndTermEndIsNotNull().stream()
                .filter(m -> m.getCommittee().getStatus() == CommitteeStatus.ACTIVE && endingSoon(m, today))
                .sorted(Comparator.comparing(CommitteeMember::getTermEnd))
                .map(m -> new TermEnding(m.getId(), m.getCommittee().getId(), m.getCommittee().getName(),
                        nameOf(m.getStaffProfile()), m.getRole(), m.getTermEnd(),
                        ChronoUnit.DAYS.between(today, m.getTermEnd())))
                .toList();
    }

    @Transactional(readOnly = true)
    public long countTermsEnding() { return termsEnding().size(); }

    // ---- members, secretaries and managers: one committee ----

    @Transactional(readOnly = true)
    public CommitteeDetail detail(Long id, User user, boolean manager) {
        Committee c = find(id);
        Optional<StaffProfile> me = staffProfiles.findByUser(user);
        if (!canRead(c, me, manager)) throw new AccessDeniedException("Only members of this committee can open it");
        LocalDate today = today();
        List<MemberView> memberViews = members.findByCommitteeOrderByTermStartAsc(c).stream()
                .sorted(Comparator.comparing((CommitteeMember m) -> !m.isCurrentOn(today))
                        .thenComparing(m -> m.getRole().ordinal())
                        .thenComparing(m -> nameOf(m.getStaffProfile()), String.CASE_INSENSITIVE_ORDER))
                .map(m -> new MemberView(m.getId(), m.getStaffProfile().getId(), nameOf(m.getStaffProfile()),
                        m.getStaffProfile().getStaffNumber(), m.getRole(), m.getBasis(), m.getTermStart(), m.getTermEnd(),
                        m.getEndedOn(), m.isCurrentOn(today), endingSoon(m, today)))
                .toList();
        List<MeetingView> meetingViews = meetings.findByCommitteeOrderByStartsAtDesc(c).stream().map(this::meetingView).toList();
        return new CommitteeDetail(c.getId(), c.getName(), c.getType(), c.getOrgUnit() == null ? null : c.getOrgUnit().getId(),
                unitName(c), c.getTermsOfReference(), c.getSecretary() == null ? null : c.getSecretary().getId(),
                nameOf(c.getSecretary()), c.getStatus(), c.getDissolvedOn(),
                c.getStatus() == CommitteeStatus.ACTIVE && canManageMeetings(c, me, manager),
                manager && c.getStatus() == CommitteeStatus.ACTIVE, memberViews, meetingViews);
    }

    /** One meeting with its agenda and minutes; members, the secretary and managers only. */
    @Transactional(readOnly = true)
    public MeetingView meeting(Long meetingId, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        if (!canRead(m.getCommittee(), staffProfiles.findByUser(user), manager)) {
            throw new AccessDeniedException("Only members of this committee can read its meetings and minutes");
        }
        return meetingView(m);
    }

    @Transactional
    public MeetingView schedule(Long committeeId, MeetingRequest req, User user, boolean manager) {
        Committee c = find(committeeId);
        requireManage(c, user, manager);
        requireActive(c);
        if (req.startsAt().isBefore(now())) throw new IllegalArgumentException("A new meeting must be in the future");
        CommitteeMeeting m = meetings.save(CommitteeMeeting.builder().committee(c).title(req.title().trim())
                .startsAt(req.startsAt()).venue(blankToNull(req.venue())).agenda(blankToNull(req.agenda())).build());
        String where = m.getVenue() == null ? "" : " at " + m.getVenue();
        notifyCommittee(c, user, c.getName() + ": " + m.getTitle() + " on " + WHEN.format(m.getStartsAt()) + where);
        return meetingView(m);
    }

    @Transactional
    public MeetingView updateMeeting(Long meetingId, MeetingRequest req, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        requireManage(m.getCommittee(), user, manager);
        if (m.getStatus() == MeetingStatus.CANCELLED) throw new IllegalArgumentException("A cancelled meeting cannot be changed");
        boolean moved = !m.getStartsAt().equals(req.startsAt())
                || !Objects.equals(m.getVenue(), blankToNull(req.venue()));
        if (moved && m.getStatus() == MeetingStatus.SCHEDULED && req.startsAt().isBefore(now())) {
            throw new IllegalArgumentException("A meeting cannot be moved into the past");
        }
        m.setTitle(req.title().trim());
        m.setStartsAt(req.startsAt());
        m.setVenue(blankToNull(req.venue()));
        m.setAgenda(blankToNull(req.agenda()));
        if (moved && m.getStatus() == MeetingStatus.SCHEDULED) {
            String where = m.getVenue() == null ? "" : " at " + m.getVenue();
            notifyCommittee(m.getCommittee(), user, m.getCommittee().getName() + ": " + m.getTitle() + " moved to "
                    + WHEN.format(m.getStartsAt()) + where);
        }
        return meetingView(m);
    }

    @Transactional
    public MeetingView cancel(Long meetingId, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        requireManage(m.getCommittee(), user, manager);
        if (m.getStatus() != MeetingStatus.SCHEDULED) throw new IllegalArgumentException("Only a scheduled meeting can be cancelled");
        m.setStatus(MeetingStatus.CANCELLED);
        notifyCommittee(m.getCommittee(), user, m.getCommittee().getName() + ": " + m.getTitle() + " on "
                + WHEN.format(m.getStartsAt()) + " has been cancelled");
        return meetingView(m);
    }

    /** Records the minutes, which marks the meeting as held. */
    @Transactional
    public MeetingView recordMinutes(Long meetingId, MinutesRequest req, User user, boolean manager) {
        CommitteeMeeting m = heldOrDue(meetingId, user, manager);
        m.setMinutes(blankToNull(req.minutes()));
        m.setStatus(MeetingStatus.HELD);
        return meetingView(m);
    }

    @Transactional
    public MeetingView uploadMinutesFile(Long meetingId, MultipartFile file, User user, boolean manager) {
        CommitteeMeeting m = heldOrDue(meetingId, user, manager);
        StoredDocument stored = storage.store(file, user);
        m.setMinutesDocument(stored);
        m.setStatus(MeetingStatus.HELD);
        return meetingView(m);
    }

    @Transactional
    public MeetingView removeMinutesFile(Long meetingId, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        requireManage(m.getCommittee(), user, manager);
        m.setMinutesDocument(null);
        return meetingView(m);
    }

    /** The uploaded minutes; members, the secretary and managers only. */
    @Transactional(readOnly = true)
    public StoredDocument minutesFile(Long meetingId, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        if (!canRead(m.getCommittee(), staffProfiles.findByUser(user), manager)) {
            throw new AccessDeniedException("Only members of this committee can read its minutes");
        }
        if (m.getMinutesDocument() == null) throw new NoSuchElementException("No minutes file has been uploaded");
        StoredDocument doc = m.getMinutesDocument();
        doc.getStorageKey(); // load it inside the transaction
        return doc;
    }

    @Transactional
    public MeetingView recordAttendance(Long meetingId, AttendanceRequest req, User user, boolean manager) {
        CommitteeMeeting m = heldOrDue(meetingId, user, manager);
        Map<Long, StaffProfile> seated = new HashMap<>();
        for (CommitteeMember cm : members.findByCommitteeOrderByTermStartAsc(m.getCommittee())) {
            seated.put(cm.getStaffProfile().getId(), cm.getStaffProfile());
        }
        Map<Long, AttendanceStatus> wanted = new LinkedHashMap<>();
        for (AttendanceEntry e : req.entries()) {
            if (!seated.containsKey(e.staffId())) throw new IllegalArgumentException("Attendance can only be taken for members");
            wanted.put(e.staffId(), e.status());
        }
        attendance.deleteByMeeting(m);
        attendance.flush();
        wanted.forEach((staffId, status) -> attendance.save(CommitteeAttendance.builder().meeting(m)
                .staffProfile(seated.get(staffId)).status(status).build()));
        if (m.getStatus() == MeetingStatus.SCHEDULED) m.setStatus(MeetingStatus.HELD);
        return meetingView(m);
    }

    // ---- action items ----

    @Transactional
    public MeetingView addAction(Long meetingId, ActionRequest req, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        requireManage(m.getCommittee(), user, manager);
        if (m.getStatus() == MeetingStatus.CANCELLED) throw new IllegalArgumentException("The meeting was cancelled");
        StaffProfile owner = actionOwner(m.getCommittee(), req.ownerId());
        actions.save(CommitteeActionItem.builder().meeting(m).description(req.description().trim()).owner(owner)
                .dueOn(req.dueOn()).build());
        if (owner.getUser() != null && owner.getUser().isEnabled()) {
            String due = req.dueOn() == null ? "" : " (due " + req.dueOn() + ")";
            notifications.notify(owner.getUser(), m.getCommittee().getName() + " gave you an action: "
                    + req.description().trim() + due, "/my-committees");
        }
        return meetingView(m);
    }

    @Transactional
    public MeetingView updateAction(Long actionId, ActionRequest req, User user, boolean manager) {
        CommitteeActionItem a = action(actionId);
        Committee c = a.getMeeting().getCommittee();
        requireManage(c, user, manager);
        a.setDescription(req.description().trim());
        a.setOwner(actionOwner(c, req.ownerId()));
        a.setDueOn(req.dueOn());
        return meetingView(a.getMeeting());
    }

    @Transactional
    public MeetingView deleteAction(Long actionId, User user, boolean manager) {
        CommitteeActionItem a = action(actionId);
        CommitteeMeeting m = a.getMeeting();
        requireManage(m.getCommittee(), user, manager);
        actions.delete(a);
        return meetingView(m);
    }

    /** The owner, the secretary or a manager marks an action done. */
    @Transactional
    public ActionView markDone(Long actionId, User user, boolean manager) {
        CommitteeActionItem a = action(actionId);
        Optional<StaffProfile> me = staffProfiles.findByUser(user);
        boolean owner = me.isPresent() && me.get().getId().equals(a.getOwner().getId());
        if (!owner && !canManageMeetings(a.getMeeting().getCommittee(), me, manager)) {
            throw new AccessDeniedException("Only the person responsible can mark this action done");
        }
        if (a.getStatus() == ActionItemStatus.DONE) throw new IllegalArgumentException("This action is already done");
        a.setStatus(ActionItemStatus.DONE);
        a.setCompletedAt(clock.instant());
        a.setCompletedBy(displayName(user));
        return actionView(a);
    }

    @Transactional
    public ActionView reopen(Long actionId, User user, boolean manager) {
        CommitteeActionItem a = action(actionId);
        requireManage(a.getMeeting().getCommittee(), user, manager);
        a.setStatus(ActionItemStatus.OPEN);
        a.setCompletedAt(null);
        a.setCompletedBy(null);
        return actionView(a);
    }

    private StaffProfile actionOwner(Committee c, Long staffId) {
        LocalDate today = today();
        boolean eligible = (c.getSecretary() != null && c.getSecretary().getId().equals(staffId))
                || currentMembers(c, today).stream().anyMatch(m -> m.getStaffProfile().getId().equals(staffId));
        if (!eligible) throw new IllegalArgumentException("An action can only be given to a member or the secretary");
        return staff(staffId);
    }

    // ---- staff: my committees ----

    @Transactional(readOnly = true)
    public MyCommittees mine(User user) {
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        if (profile.isEmpty()) return new MyCommittees(List.of(), List.of(), List.of(), List.of());
        StaffProfile me = profile.get();
        LocalDate today = today();
        LocalDateTime now = now();

        List<MyMembership> memberships = new ArrayList<>();
        Set<Committee> mineCommittees = new LinkedHashSet<>();
        for (CommitteeMember m : members.findByStaffProfile(me)) {
            Committee c = m.getCommittee();
            if (c.getStatus() != CommitteeStatus.ACTIVE || !m.isCurrentOn(today)) continue;
            mineCommittees.add(c);
            memberships.add(new MyMembership(c.getId(), c.getName(), c.getType(), m.getRole(), m.getBasis(),
                    m.getTermStart(), m.getTermEnd(), isSecretary(c, me)));
        }
        for (Committee c : committees.findBySecretary(me)) {
            if (c.getStatus() != CommitteeStatus.ACTIVE || mineCommittees.contains(c)) continue;
            mineCommittees.add(c);
            memberships.add(new MyMembership(c.getId(), c.getName(), c.getType(), MemberRole.SECRETARY,
                    MembershipBasis.APPOINTED, null, null, true));
        }
        memberships.sort(Comparator.comparing(MyMembership::committeeName, String.CASE_INSENSITIVE_ORDER));

        List<CommitteeMeeting> all = mineCommittees.isEmpty() ? List.of() : meetings.findByCommitteeInOrderByStartsAtDesc(mineCommittees);
        List<MeetingBrief> upcoming = all.stream()
                .filter(m -> m.getStatus() == MeetingStatus.SCHEDULED && !m.getStartsAt().isBefore(now))
                .sorted(Comparator.comparing(CommitteeMeeting::getStartsAt))
                .map(CommitteeService::brief).toList();
        List<MeetingBrief> recent = all.stream()
                .filter(m -> m.getStatus() == MeetingStatus.HELD)
                .limit(10).map(CommitteeService::brief).toList();
        List<ActionView> mineActions = actions.findByOwnerOrderByDueOnAsc(me).stream()
                .sorted(Comparator.comparing((CommitteeActionItem a) -> a.getStatus() == ActionItemStatus.DONE)
                        .thenComparing(a -> a.getDueOn() == null ? LocalDate.MAX : a.getDueOn()))
                .map(this::actionView).toList();
        return new MyCommittees(memberships, upcoming, recent, mineActions);
    }

    /** Open action items the person is responsible for, for the "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<ActionView> openActionsFor(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> actions.findByOwnerAndStatus(p, ActionItemStatus.OPEN).stream().map(this::actionView).toList())
                .orElse(List.of());
    }

    // ---- access ----

    private boolean canRead(Committee c, Optional<StaffProfile> me, boolean manager) {
        if (manager) return true;
        if (me.isEmpty()) return false;
        if (isSecretary(c, me.get())) return true;
        LocalDate today = today();
        return members.findByCommitteeOrderByTermStartAsc(c).stream()
                .anyMatch(m -> m.getStaffProfile().getId().equals(me.get().getId()) && m.isCurrentOn(today));
    }

    private static boolean canManageMeetings(Committee c, Optional<StaffProfile> me, boolean manager) {
        return manager || (me.isPresent() && isSecretary(c, me.get()));
    }

    private void requireManage(Committee c, User user, boolean manager) {
        if (!canManageMeetings(c, staffProfiles.findByUser(user), manager)) {
            throw new AccessDeniedException("Only the committee secretary or HR can manage its meetings");
        }
    }

    private static boolean isSecretary(Committee c, StaffProfile p) {
        return c.getSecretary() != null && c.getSecretary().getId().equals(p.getId());
    }

    private CommitteeMeeting heldOrDue(Long meetingId, User user, boolean manager) {
        CommitteeMeeting m = meetingById(meetingId);
        requireManage(m.getCommittee(), user, manager);
        if (m.getStatus() == MeetingStatus.CANCELLED) throw new IllegalArgumentException("The meeting was cancelled");
        if (m.getStartsAt().isAfter(now())) throw new IllegalArgumentException("Minutes and attendance can be recorded once the meeting has started");
        return m;
    }

    private static void requireActive(Committee c) {
        if (c.getStatus() != CommitteeStatus.ACTIVE) throw new IllegalArgumentException("This committee has been dissolved");
    }

    /** Tells current members and the secretary, except the person who made the change. */
    private void notifyCommittee(Committee c, User actor, String message) {
        Map<Long, User> recipients = new LinkedHashMap<>();
        for (CommitteeMember m : currentMembers(c, today())) {
            User u = m.getStaffProfile().getUser();
            if (u != null) recipients.put(u.getId(), u);
        }
        if (c.getSecretary() != null && c.getSecretary().getUser() != null) {
            recipients.put(c.getSecretary().getUser().getId(), c.getSecretary().getUser());
        }
        if (actor != null && actor.getId() != null) recipients.remove(actor.getId());
        recipients.values().stream().filter(User::isEnabled).forEach(u -> notifications.notify(u, message, link(c)));
    }

    // ---- mapping ----

    private MeetingView meetingView(CommitteeMeeting m) {
        List<AttendanceView> present = attendance.findByMeeting(m).stream()
                .map(a -> new AttendanceView(a.getStaffProfile().getId(), nameOf(a.getStaffProfile()), a.getStatus()))
                .sorted(Comparator.comparing(AttendanceView::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
        List<ActionView> items = actions.findByMeetingOrderByCreatedAtAsc(m).stream().map(this::actionView).toList();
        return new MeetingView(m.getId(), m.getCommittee().getId(), m.getCommittee().getName(), m.getTitle(), m.getStartsAt(),
                m.getVenue(), m.getAgenda(), m.getMinutes(),
                m.getMinutesDocument() == null ? null : m.getMinutesDocument().getOriginalFilename(),
                m.getStatus(), present, items);
    }

    private ActionView actionView(CommitteeActionItem a) {
        CommitteeMeeting m = a.getMeeting();
        boolean overdue = a.getStatus() == ActionItemStatus.OPEN && a.getDueOn() != null && a.getDueOn().isBefore(today());
        return new ActionView(a.getId(), m.getId(), m.getCommittee().getId(), m.getCommittee().getName(), m.getTitle(),
                m.getStartsAt(), a.getDescription(), a.getOwner().getId(), nameOf(a.getOwner()), a.getDueOn(),
                a.getStatus(), a.getCompletedAt(), a.getCompletedBy(), overdue);
    }

    private static MeetingBrief brief(CommitteeMeeting m) {
        return new MeetingBrief(m.getId(), m.getCommittee().getId(), m.getCommittee().getName(), m.getTitle(),
                m.getStartsAt(), m.getVenue(), m.getStatus(), m.getMinutes() != null || m.getMinutesDocument() != null);
    }

    private List<CommitteeMember> currentMembers(Committee c, LocalDate today) {
        return members.findByCommitteeOrderByTermStartAsc(c).stream().filter(m -> m.isCurrentOn(today)).toList();
    }

    private static boolean endingSoon(CommitteeMember m, LocalDate today) {
        return m.isCurrentOn(today) && m.getTermEnd() != null && !m.getTermEnd().isAfter(today.plusDays(TERM_ENDING_DAYS));
    }

    private static String unitName(Committee c) { return c.getOrgUnit() == null ? null : c.getOrgUnit().getName(); }

    private static String link(Committee c) { return "/committees/" + c.getId(); }

    static String nameOf(StaffProfile s) {
        if (s == null) return null;
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String label(String value) {
        String words = value.toLowerCase().replace('_', ' ');
        return words.equals("ex officio") ? "an ex-officio member" : (words.startsWith("a") || words.startsWith("e") ? "an " : "a ") + words;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    private Committee find(Long id) {
        return committees.findById(id).orElseThrow(() -> new NoSuchElementException("Committee not found"));
    }

    private CommitteeMember member(Long id) {
        return members.findById(id).orElseThrow(() -> new NoSuchElementException("Membership not found"));
    }

    private CommitteeMeeting meetingById(Long id) {
        return meetings.findById(id).orElseThrow(() -> new NoSuchElementException("Meeting not found"));
    }

    private CommitteeActionItem action(Long id) {
        return actions.findById(id).orElseThrow(() -> new NoSuchElementException("Action item not found"));
    }

    private StaffProfile staff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new IllegalArgumentException("Staff member not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }

    private LocalDateTime now() { return LocalDateTime.now(clock); }
}
