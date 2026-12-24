package com.uniservice.helpdesk.service;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.helpdesk.dto.HelpdeskDtos.*;
import com.uniservice.helpdesk.entity.*;
import com.uniservice.helpdesk.repository.HelpdeskMessageRepository;
import com.uniservice.helpdesk.repository.HelpdeskServiceTargetRepository;
import com.uniservice.helpdesk.repository.HelpdeskTicketRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The HR helpdesk. Staff raise tickets; HR officers (HELPDESK_MANAGE) assign, reply, keep internal notes and resolve.
 * After a resolution the staff member has {@value #REOPEN_DAYS} days to confirm or reopen it; then it closes on its own.
 * Each category has service targets in working days (Monday to Friday) for the first reply and for resolution.
 */
@Service
@RequiredArgsConstructor
public class HelpdeskService {

    public static final int REOPEN_DAYS = 7;
    public static final String MANAGE = "HELPDESK_MANAGE";
    static final int DEFAULT_FIRST_REPLY_DAYS = 2;
    static final int DEFAULT_RESOLUTION_DAYS = 10;
    private static final String MY_LINK = "/my-hr-requests";
    private static final String HR_LINK = "/helpdesk";
    private static final List<TicketStatus> ACTIVE = List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_ON_STAFF);

    private final HelpdeskTicketRepository tickets;
    private final HelpdeskMessageRepository messages;
    private final HelpdeskServiceTargetRepository targets;
    private final StaffProfileRepository staffProfiles;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public List<TicketSummary> mine(User user) {
        return tickets.findByStaffProfileOrderByCreatedAtDescIdDesc(myProfile(user)).stream().map(this::summary).toList();
    }

    @Transactional
    public TicketDetail create(User user, TicketInput in, MultipartFile file) {
        StaffProfile me = myProfile(user);
        String subject = required(in.subject(), "Give your request a subject", 200);
        String body = required(in.message(), "Write your message to HR", 4000);
        LocalDate today = today();
        HelpdeskServiceTarget target = target(in.category());
        HelpdeskTicket t = HelpdeskTicket.builder()
                .reference(nextReference())
                .staffProfile(me)
                .category(in.category())
                .subject(subject)
                .status(TicketStatus.OPEN)
                .priority(TicketPriority.NORMAL)
                .firstReplyDue(addWorkingDays(today, target.getFirstReplyDays()))
                .resolutionDue(addWorkingDays(today, target.getResolutionDays()))
                .build();
        t.setCreatedAt(clock.instant());
        t.setUpdatedAt(clock.instant());
        post(t, message(user, false, false, body, file));
        return detail(tickets.save(t), false);
    }

    @Transactional(readOnly = true)
    public TicketDetail myTicket(Long id, User user) {
        HelpdeskTicket t = find(id);
        requireOwner(t, user);
        return detail(t, false);
    }

    @Transactional
    public TicketDetail staffReply(Long id, User user, String text, MultipartFile file) {
        HelpdeskTicket t = find(id);
        requireOwner(t, user);
        closeIfExpired(t);
        if (t.getStatus() == TicketStatus.RESOLVED) throw new IllegalArgumentException("This request is resolved. Reopen it if it is not sorted out.");
        if (t.getStatus() == TicketStatus.CLOSED) throw new IllegalArgumentException("This request is closed. Raise a new request instead.");
        post(t, message(user, false, false, required(text, "Write your reply", 4000), file));
        if (t.getStatus() == TicketStatus.WAITING_ON_STAFF) t.setStatus(t.getAssignee() == null ? TicketStatus.OPEN : TicketStatus.IN_PROGRESS);
        touch(t);
        if (t.getAssignee() != null) {
            notifications.notify(t.getAssignee(), staffName(t.getStaffProfile()) + " replied on " + t.getReference() + ": " + t.getSubject(), HR_LINK);
        }
        return detail(t, false);
    }

    @Transactional
    public TicketDetail confirm(Long id, User user) {
        HelpdeskTicket t = find(id);
        requireOwner(t, user);
        closeIfExpired(t);
        if (t.getStatus() != TicketStatus.RESOLVED) throw new IllegalArgumentException("Only a resolved request can be confirmed");
        t.setStatus(TicketStatus.CLOSED);
        t.setClosedAt(clock.instant());
        touch(t);
        return detail(t, false);
    }

    @Transactional
    public TicketDetail reopen(Long id, User user, String reason) {
        HelpdeskTicket t = find(id);
        requireOwner(t, user);
        closeIfExpired(t);
        if (t.getStatus() == TicketStatus.CLOSED) {
            throw new IllegalArgumentException("This request is closed. It can only be reopened within " + REOPEN_DAYS + " days of being resolved; raise a new request instead.");
        }
        if (t.getStatus() != TicketStatus.RESOLVED) throw new IllegalArgumentException("Only a resolved request can be reopened");
        post(t, message(user, false, false, "Reopened: " + required(reason, "Say why the request is not sorted out", 3990), null));
        t.setStatus(t.getAssignee() == null ? TicketStatus.OPEN : TicketStatus.IN_PROGRESS);
        t.setResolvedAt(null);
        t.setResolvedBy(null);
        t.setReopenCount(t.getReopenCount() + 1);
        touch(t);
        if (t.getAssignee() != null) {
            notifications.notify(t.getAssignee(), staffName(t.getStaffProfile()) + " reopened " + t.getReference() + ": " + t.getSubject(), HR_LINK);
        }
        return detail(t, false);
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<TicketSummary> queue(User user, TicketStatus status, HelpdeskCategory category, Long assigneeId,
                                     boolean unassigned, boolean overdueOnly) {
        return tickets.findTop2000ByOrderByCreatedAtDescIdDesc().stream()
                .filter(t -> !isOwner(t, user))
                .filter(t -> status == null || t.getStatus() == status)
                .filter(t -> category == null || t.getCategory() == category)
                .filter(t -> assigneeId == null || (t.getAssignee() != null && t.getAssignee().getId().equals(assigneeId)))
                .filter(t -> !unassigned || t.getAssignee() == null)
                .map(this::summary)
                .filter(s -> !overdueOnly || s.overdue())
                .sorted(Comparator.comparing(TicketSummary::overdue).reversed()
                        .thenComparing(s -> !s.status().active())
                        .thenComparing(s -> -s.priority().ordinal())
                        .thenComparing(TicketSummary::createdAt))
                .toList();
    }

    @Transactional(readOnly = true)
    public TicketDetail manageTicket(Long id, User user) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        return detail(t, true);
    }

    @Transactional(readOnly = true)
    public List<Officer> officers() {
        return tickets.findEnabledUsersWithPermission(MANAGE).stream()
                .map(u -> new Officer(u.getId(), displayName(u)))
                .sorted(Comparator.comparing(Officer::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public TicketDetail assign(Long id, Long assigneeId, User user) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        if (t.getStatus() == TicketStatus.CLOSED) throw new IllegalArgumentException("This request is closed");
        if (assigneeId == null) {
            t.setAssignee(null);
            if (t.getStatus() == TicketStatus.IN_PROGRESS) t.setStatus(TicketStatus.OPEN);
        } else {
            User officer = tickets.findEnabledUsersWithPermission(MANAGE).stream()
                    .filter(u -> u.getId().equals(assigneeId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Choose an HR officer who handles the helpdesk"));
            if (isOwner(t, officer)) throw new IllegalArgumentException("A request cannot be assigned to the person who raised it");
            t.setAssignee(officer);
            if (t.getStatus() == TicketStatus.OPEN) t.setStatus(TicketStatus.IN_PROGRESS);
            if (!officer.getId().equals(user.getId())) {
                notifications.notify(officer, displayName(user) + " assigned you " + t.getReference() + ": " + t.getSubject(), HR_LINK);
            }
        }
        touch(t);
        return detail(t, true);
    }

    @Transactional
    public TicketDetail setPriority(Long id, TicketPriority priority, User user) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        if (priority == null) throw new IllegalArgumentException("Choose a priority");
        t.setPriority(priority);
        touch(t);
        return detail(t, true);
    }

    /** A reply the staff member sees and is told about. {@code waitingOnStaff} hands the ticket back to them. */
    @Transactional
    public TicketDetail hrReply(Long id, User user, String text, boolean waitingOnStaff, MultipartFile file) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        if (!t.getStatus().active()) throw new IllegalArgumentException("This request is " + label(t.getStatus()) + ". Add an internal note instead.");
        post(t, message(user, true, false, required(text, "Write your reply", 4000), file));
        if (t.getFirstRepliedAt() == null) t.setFirstRepliedAt(clock.instant());
        if (t.getAssignee() == null) t.setAssignee(user);
        t.setStatus(waitingOnStaff ? TicketStatus.WAITING_ON_STAFF : TicketStatus.IN_PROGRESS);
        touch(t);
        notifyStaff(t, "HR replied to your request " + t.getReference() + ": " + t.getSubject()
                + (waitingOnStaff ? ". HR is waiting for your reply." : "."));
        return detail(t, true);
    }

    /** A note for HR only: the staff member never sees it and is not told about it. */
    @Transactional
    public TicketDetail note(Long id, User user, String text, MultipartFile file) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        post(t, message(user, true, true, required(text, "Write the note", 4000), file));
        touch(t);
        return detail(t, true);
    }

    @Transactional
    public TicketDetail resolve(Long id, User user, String text) {
        HelpdeskTicket t = find(id);
        requireNotOwner(t, user);
        if (!t.getStatus().active()) throw new IllegalArgumentException("This request is already " + label(t.getStatus()));
        post(t, message(user, true, false, required(text, "Say how the request was resolved", 4000), null));
        Instant now = clock.instant();
        if (t.getFirstRepliedAt() == null) t.setFirstRepliedAt(now);
        if (t.getAssignee() == null) t.setAssignee(user);
        t.setStatus(TicketStatus.RESOLVED);
        t.setResolvedAt(now);
        t.setResolvedBy(displayName(user));
        touch(t);
        notifyStaff(t, "HR has resolved your request " + t.getReference() + ": " + t.getSubject()
                + ". Confirm it, or reopen it within " + REOPEN_DAYS + " days if it is not sorted out.");
        return detail(t, true);
    }

    @Transactional(readOnly = true)
    public List<ServiceTarget> serviceTargets() {
        return Arrays.stream(HelpdeskCategory.values()).map(c -> {
            HelpdeskServiceTarget t = target(c);
            return new ServiceTarget(c, t.getFirstReplyDays(), t.getResolutionDays());
        }).toList();
    }

    /** New targets apply to tickets raised from now on. */
    @Transactional
    public List<ServiceTarget> updateTargets(List<TargetInput> in) {
        for (TargetInput i : in) {
            if (i.firstReplyDays() < 1 || i.resolutionDays() < 1) throw new IllegalArgumentException("Targets must be at least one working day");
            if (i.resolutionDays() < i.firstReplyDays()) throw new IllegalArgumentException("The resolution target cannot be shorter than the first-reply target");
            HelpdeskServiceTarget t = targets.findByCategory(i.category())
                    .orElseGet(() -> HelpdeskServiceTarget.builder().category(i.category()).build());
            t.setFirstReplyDays(i.firstReplyDays());
            t.setResolutionDays(i.resolutionDays());
            targets.save(t);
        }
        return serviceTargets();
    }

    /** Tickets raised from {@code from} to {@code to} (default: the last twelve months), by month and category. */
    @Transactional(readOnly = true)
    public Report report(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1).minusMonths(11) : from;
        if (end.isBefore(start)) throw new IllegalArgumentException("The end date cannot be before the start date");
        ZoneId zone = clock.getZone();
        List<HelpdeskTicket> found = tickets.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                start.atStartOfDay(zone).toInstant(), end.plusDays(1).atStartOfDay(zone).toInstant());
        DateTimeFormatter month = DateTimeFormatter.ofPattern("yyyy-MM");
        Map<String, Map<HelpdeskCategory, Long>> byMonth = new TreeMap<>();
        for (HelpdeskTicket t : found) {
            String m = t.getCreatedAt().atZone(zone).format(month);
            byMonth.computeIfAbsent(m, k -> new EnumMap<>(HelpdeskCategory.class)).merge(t.getCategory(), 1L, Long::sum);
        }
        List<MonthCount> monthCounts = new ArrayList<>();
        byMonth.forEach((m, counts) -> counts.forEach((c, n) -> monthCounts.add(new MonthCount(m, c, n))));
        Map<HelpdeskCategory, List<HelpdeskTicket>> byCategory = found.stream()
                .collect(Collectors.groupingBy(HelpdeskTicket::getCategory, () -> new EnumMap<>(HelpdeskCategory.class), Collectors.toList()));
        List<CategoryStats> categoryStats = byCategory.entrySet().stream().map(e -> new CategoryStats(e.getKey(),
                e.getValue().size(), averageFirstReplyHours(e.getValue()), averageResolutionHours(e.getValue()),
                firstReplyMetPercent(e.getValue()))).toList();
        return new Report(start, end, found.size(), averageFirstReplyHours(found), averageResolutionHours(found),
                monthCounts, categoryStats);
    }

    // ---- scheduled ----

    /** Closes tickets resolved more than {@value #REOPEN_DAYS} days ago that the staff member neither confirmed nor reopened. */
    @Transactional
    public int autoClose() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(REOPEN_DAYS));
        List<HelpdeskTicket> due = tickets.findByStatusAndResolvedAtBefore(TicketStatus.RESOLVED, cutoff);
        for (HelpdeskTicket t : due) {
            close(t);
            notifyStaff(t, "Your request " + t.getReference() + " has been closed. Raise a new request if you need more help.");
        }
        return due.size();
    }

    // ---- dashboard ----

    /** Staff: tickets waiting on them and resolutions to confirm. HR: overdue, unassigned and their own open tickets. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(p -> tickets.findByStaffProfileOrderByCreatedAtDescIdDesc(p).forEach(t -> {
            if (t.getStatus() == TicketStatus.WAITING_ON_STAFF) {
                out.add(PendingAction.item("HR requests", "Reply to HR: " + t.getSubject(), t.getReference() + " is waiting for your reply", MY_LINK, null, today));
            } else if (t.getStatus() == TicketStatus.RESOLVED && reopenUntil(t) != null && !today.isAfter(reopenUntil(t))) {
                out.add(PendingAction.item("HR requests", "Confirm or reopen: " + t.getSubject(),
                        t.getReference() + " was resolved. It closes on its own after " + reopenUntil(t), MY_LINK, reopenUntil(t), today));
            }
        }));
        if (authorities.contains(MANAGE)) {
            List<HelpdeskTicket> active = tickets.findByStatusInOrderByCreatedAtAsc(ACTIVE).stream().filter(t -> !isOwner(t, user)).toList();
            long overdue = active.stream().filter(t -> isOverdue(t, today)).count();
            long unassigned = active.stream().filter(t -> t.getAssignee() == null).count();
            long mineToAnswer = active.stream().filter(t -> t.getAssignee() != null && t.getAssignee().getId().equals(user.getId())
                    && t.getStatus() != TicketStatus.WAITING_ON_STAFF).count();
            if (overdue > 0) out.add(new PendingAction("Helpdesk", "Overdue helpdesk tickets", "Past their reply or resolution target", HR_LINK, null, true, (int) overdue));
            if (unassigned > 0) out.add(PendingAction.queue("Helpdesk", "Helpdesk tickets to assign", HR_LINK, unassigned));
            if (mineToAnswer > 0) out.add(PendingAction.queue("Helpdesk", "Helpdesk tickets assigned to you", HR_LINK, mineToAnswer));
        }
        return out;
    }

    // ---- rules ----

    /** {@code days} working days (Monday to Friday) after {@code from}. */
    public static LocalDate addWorkingDays(LocalDate from, int days) {
        LocalDate d = from;
        int added = 0;
        while (added < days) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) added++;
        }
        return d;
    }

    static boolean firstReplyOverdue(HelpdeskTicket t, LocalDate today) {
        return t.getFirstRepliedAt() == null && t.getStatus().active() && today.isAfter(t.getFirstReplyDue());
    }

    /** Waiting on the staff member pauses the resolution target: the delay is theirs. */
    static boolean resolutionOverdue(HelpdeskTicket t, LocalDate today) {
        return t.getStatus().active() && t.getStatus() != TicketStatus.WAITING_ON_STAFF && today.isAfter(t.getResolutionDue());
    }

    static boolean isOverdue(HelpdeskTicket t, LocalDate today) {
        return firstReplyOverdue(t, today) || resolutionOverdue(t, today);
    }

    private LocalDate reopenUntil(HelpdeskTicket t) {
        return t.getResolvedAt() == null ? null : t.getResolvedAt().atZone(clock.getZone()).toLocalDate().plusDays(REOPEN_DAYS);
    }

    private boolean canReopen(HelpdeskTicket t) {
        return t.getStatus() == TicketStatus.RESOLVED && t.getResolvedAt() != null
                && clock.instant().isBefore(t.getResolvedAt().plus(Duration.ofDays(REOPEN_DAYS)));
    }

    /** A resolved ticket past its reopen window counts as closed even before the nightly job has run. */
    private void closeIfExpired(HelpdeskTicket t) {
        if (t.getStatus() == TicketStatus.RESOLVED && !canReopen(t)) close(t);
    }

    private void close(HelpdeskTicket t) {
        t.setStatus(TicketStatus.CLOSED);
        t.setClosedAt(clock.instant());
        t.setAutoClosed(true);
        touch(t);
    }

    // ---- helpers ----

    String nextReference() {
        return String.format("HD-%d-%05d", today().getYear(), tickets.nextSerial());
    }

    private HelpdeskServiceTarget target(HelpdeskCategory c) {
        return targets.findByCategory(c).orElseGet(() -> HelpdeskServiceTarget.builder()
                .category(c).firstReplyDays(DEFAULT_FIRST_REPLY_DAYS).resolutionDays(DEFAULT_RESOLUTION_DAYS).build());
    }

    /** Adds the message; on a ticket already saved it is inserted at once so the response carries its id. */
    private void post(HelpdeskTicket t, HelpdeskMessage m) {
        t.addMessage(m);
        if (t.getId() != null) messages.save(m);
    }

    private HelpdeskMessage message(User author, boolean fromHr, boolean internal, String body, MultipartFile file) {
        StoredDocument stored = file == null || file.isEmpty() ? null : storage.store(file, author);
        HelpdeskMessage m = HelpdeskMessage.builder()
                .author(author).authorName(displayName(author)).fromHr(fromHr).internal(internal).body(body).attachment(stored)
                .build();
        m.setCreatedAt(clock.instant());
        m.setUpdatedAt(clock.instant());
        return m;
    }

    /** The attachment of a message, for the ticket's owner (never on an internal note) or, with {@code manager}, for HR. */
    @Transactional(readOnly = true)
    public StoredDocument attachment(Long messageId, User user, boolean manager) {
        HelpdeskMessage m = messages.findById(messageId).orElseThrow(() -> new NoSuchElementException("Message not found"));
        HelpdeskTicket t = m.getTicket();
        if (manager) {
            requireNotOwner(t, user);
        } else {
            requireOwner(t, user);
            if (m.isInternal()) throw new NoSuchElementException("Message not found");
        }
        StoredDocument doc = m.getAttachment();
        if (doc == null) throw new NoSuchElementException("No file was attached");
        doc.getOriginalFilename(); // load it inside the transaction
        return doc;
    }

    private void notifyStaff(HelpdeskTicket t, String message) {
        User staff = t.getStaffProfile().getUser();
        if (staff != null) notifications.notify(staff, message, MY_LINK);
    }

    private TicketDetail detail(HelpdeskTicket t, boolean forHr) {
        List<MessageView> views = t.getMessages().stream()
                .filter(m -> forHr || !m.isInternal())
                .map(m -> new MessageView(m.getId(), m.getAuthorName(), m.isFromHr(), m.isInternal(), m.getBody(),
                        fileInfo(m.getAttachment()), m.getCreatedAt()))
                .toList();
        return new TicketDetail(summary(t), views, canReopen(t));
    }

    private TicketSummary summary(HelpdeskTicket t) {
        LocalDate today = today();
        StaffProfile s = t.getStaffProfile();
        boolean firstLate = firstReplyOverdue(t, today);
        boolean resolutionLate = resolutionOverdue(t, today);
        return new TicketSummary(t.getId(), t.getReference(), s.getId(), staffName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), t.getCategory(), t.getSubject(), t.getStatus(),
                t.getPriority(), t.getAssignee() == null ? null : t.getAssignee().getId(),
                t.getAssignee() == null ? null : displayName(t.getAssignee()), t.getCreatedAt(), t.getUpdatedAt(),
                t.getFirstReplyDue(), t.getResolutionDue(), t.getFirstRepliedAt(), t.getResolvedAt(), t.getClosedAt(),
                t.isAutoClosed(), t.getStatus() == TicketStatus.RESOLVED ? reopenUntil(t) : null,
                firstLate, resolutionLate, firstLate || resolutionLate);
    }

    private static Double averageFirstReplyHours(List<HelpdeskTicket> list) {
        return averageHours(list.stream().filter(t -> t.getFirstRepliedAt() != null)
                .map(t -> Duration.between(t.getCreatedAt(), t.getFirstRepliedAt())).toList());
    }

    private static Double averageResolutionHours(List<HelpdeskTicket> list) {
        return averageHours(list.stream().filter(t -> t.getResolvedAt() != null)
                .map(t -> Duration.between(t.getCreatedAt(), t.getResolvedAt())).toList());
    }

    private Integer firstReplyMetPercent(List<HelpdeskTicket> list) {
        List<HelpdeskTicket> replied = list.stream().filter(t -> t.getFirstRepliedAt() != null).toList();
        if (replied.isEmpty()) return null;
        long met = replied.stream()
                .filter(t -> !t.getFirstRepliedAt().atZone(clock.getZone()).toLocalDate().isAfter(t.getFirstReplyDue()))
                .count();
        return (int) Math.round(100.0 * met / replied.size());
    }

    private static Double averageHours(List<Duration> durations) {
        if (durations.isEmpty()) return null;
        double minutes = durations.stream().mapToLong(Duration::toMinutes).average().orElse(0);
        return Math.round(minutes / 6.0) / 10.0;
    }

    private static FileInfo fileInfo(StoredDocument d) {
        return d == null ? null : new FileInfo(d.getOriginalFilename(), d.getSizeBytes());
    }

    private void touch(HelpdeskTicket t) { t.setUpdatedAt(clock.instant()); }

    private static String required(String value, String message, int max) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
        String v = value.trim();
        if (v.length() > max) throw new IllegalArgumentException("Keep it to " + max + " characters");
        return v;
    }

    private static String label(TicketStatus s) { return s.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private void requireOwner(HelpdeskTicket t, User user) {
        if (!isOwner(t, user)) throw new AccessDeniedException("This request is not yours");
    }

    private void requireNotOwner(HelpdeskTicket t, User user) {
        if (isOwner(t, user)) throw new AccessDeniedException("Another HR officer must handle your own request");
    }

    private static boolean isOwner(HelpdeskTicket t, User user) {
        User owner = t.getStaffProfile().getUser();
        return owner != null && user != null && owner.getId().equals(user.getId());
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private HelpdeskTicket find(Long id) {
        return tickets.findById(id).orElseThrow(() -> new NoSuchElementException("Request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
