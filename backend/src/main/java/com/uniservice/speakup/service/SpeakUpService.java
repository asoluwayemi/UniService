package com.uniservice.speakup.service;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.speakup.dto.SpeakUpDtos.*;
import com.uniservice.speakup.entity.*;
import com.uniservice.speakup.repository.CaseMessageRepository;
import com.uniservice.speakup.repository.CaseNoteRepository;
import com.uniservice.speakup.repository.SpeakUpCaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Grievances and whistleblowing reports ("Speak up").
 * <ul>
 *   <li>Grievances are always named, and only the reporter and the assigned handler can read them.</li>
 *   <li>Whistleblowing reports may be anonymous. Then no account is linked, {@code created_by} stays empty, the time is
 *   kept to the day only, and the reporter gets a reference plus a random access code (only its hash is stored).</li>
 *   <li>Handlers need {@link #HANDLE} (checked with step-up in the controller). Only the assigned handler can open a
 *   case, and every opening is written to the audit log. Nobody can be given a case they reported or are named in.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SpeakUpService {

    public static final String HANDLE = "SPEAKUP_HANDLE";
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String WRONG_CODE = "That reference and access code do not match a report.";
    private static final String HANDLER_LINK = "/speak-up/cases";
    private static final String REPORTER_LINK = "/speak-up";

    private final SpeakUpCaseRepository cases;
    private final CaseMessageRepository messages;
    private final CaseNoteRepository notes;
    private final UserRepository users;
    private final NotificationService notifications;
    private final AuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    // ---- reporters: named ----

    @Transactional
    public ReporterView submit(SubmitRequest request, User reporter) {
        if (request.anonymous()) {
            throw new IllegalArgumentException("Use the anonymous form to file an anonymous report");
        }
        SpeakUpCase c = newCase(request, reporter);
        c.setReporter(reporter);
        c.setCreatedBy(reporter.getUsername());
        c.setUpdatedBy(reporter.getUsername());
        cases.save(c);
        String what = c.getKind() == CaseKind.GRIEVANCE ? "grievance" : "whistleblowing report";
        for (User handler : eligibleHandlers(c)) {
            notifications.notify(handler, "A new " + what + " was received (" + c.getReference() + ").", HANDLER_LINK);
        }
        return reporterView(c);
    }

    @Transactional(readOnly = true)
    public List<ReporterView> mine(User reporter) {
        return cases.reportedBy(reporter).stream().map(this::reporterView).toList();
    }

    @Transactional
    public ReporterView messageAsReporter(Long id, String body, User reporter) {
        SpeakUpCase c = find(id);
        if (!c.reportedBy(reporter)) throw new AccessDeniedException("Not your case");
        addReporterMessage(c, body, reporter.getUsername());
        return reporterView(c);
    }

    // ---- reporters: anonymous (no account is ever read or stored) ----

    @Transactional
    public AnonymousReceipt submitAnonymous(SubmitRequest request) {
        if (request.kind() != CaseKind.WHISTLEBLOWING || !request.anonymous()) {
            throw new IllegalArgumentException("Only whistleblowing reports can be filed anonymously");
        }
        SpeakUpCase c = newCase(request, null);
        c.setAnonymous(true);
        String code = randomCode();
        c.setAccessCodeHash(hash(code));
        Instant day = today();
        c.setCreatedAt(day);
        c.setUpdatedAt(day);
        cases.save(c);
        // No notification here: its exact time could be matched against who was signed in. Handlers see the case in
        // 'Waiting for you' instead.
        return new AnonymousReceipt(c.getReference(), code);
    }

    @Transactional(readOnly = true)
    public ReporterView anonymousView(AccessRequest request) {
        return reporterView(unlock(request.reference(), request.accessCode()));
    }

    @Transactional
    public ReporterView messageAsAnonymous(AnonymousMessageRequest request) {
        SpeakUpCase c = unlock(request.reference(), request.accessCode());
        addReporterMessage(c, request.body(), null);
        return reporterView(c);
    }

    // ---- handlers ----

    @Transactional(readOnly = true)
    public HandlerQueue queue(User handler, String ip) {
        audit.record(handler.getUsername(), "LIST", "/api/speak-up/cases", 200, ip);
        List<CaseSummary> mine = cases.handledBy(handler).stream().map(c -> summary(c, true)).toList();
        List<CaseSummary> unassigned = cases.unassignedFor(handler).stream().map(c -> summary(c, false)).toList();
        return new HandlerQueue(mine, unassigned);
    }

    @Transactional(readOnly = true)
    public HandlerView view(Long id, User handler, String ip) {
        SpeakUpCase c = find(id);
        if (!c.handledBy(handler)) {
            audit.record(handler.getUsername(), "VIEW", "/api/speak-up/cases/" + id + " (refused)", 403, ip);
            throw new AccessDeniedException("Only the assigned handler can open this case");
        }
        audit.record(handler.getUsername(), "VIEW", "/api/speak-up/cases/" + id, 200, ip);
        return handlerView(c);
    }

    /** People who could take the case: handlers who did not report it and are not named in it. */
    @Transactional(readOnly = true)
    public List<PersonView> handlerOptions(Long id, User actor) {
        SpeakUpCase c = find(id);
        requireCanAssign(c, actor);
        return eligibleHandlers(c).stream().map(u -> new PersonView(u.getId(), name(u))).toList();
    }

    @Transactional
    public HandlerView assign(Long id, Long handlerUserId, User actor) {
        SpeakUpCase c = find(id);
        requireCanAssign(c, actor);
        requireOpen(c);
        User target = users.findById(handlerUserId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (c.names(target) || c.reportedBy(target)) {
            throw new IllegalArgumentException("This person reported the case or is named in it, so they cannot handle it");
        }
        if (!target.isEnabled() || !hasHandlePermission(target)) {
            throw new IllegalArgumentException("This person is not a grievance officer");
        }
        c.setHandler(target);
        c.setAssignedAt(clock.instant());
        touch(c, actor);
        if (!target.getId().equals(actor.getId())) {
            notifications.notify(target, "Case " + c.getReference() + " was assigned to you.", HANDLER_LINK);
        }
        // The new handler sees the case; anyone else (including a previous handler) no longer does.
        return target.getId().equals(actor.getId()) ? handlerView(c) : null;
    }

    @Transactional
    public HandlerView changeStatus(Long id, StatusRequest request, User handler) {
        SpeakUpCase c = handled(id, handler);
        requireOpen(c);
        SpeakUpStatus to = request.status();
        if (!allowed(c.getStatus(), to)) {
            throw new IllegalArgumentException("A case cannot go from " + label(c.getStatus()) + " to " + label(to));
        }
        if (to.isClosed()) {
            if (request.outcome() == null || request.outcome().isBlank()) {
                throw new IllegalArgumentException("Write the outcome before closing the case");
            }
            c.setOutcome(request.outcome().trim());
            c.setClosedAt(clock.instant());
            c.setAwaitingHandler(false);
        }
        c.setStatus(to);
        touch(c, handler);
        notifyReporter(c, "Your case " + c.getReference() + " is now " + label(to) + ".");
        return handlerView(c);
    }

    @Transactional
    public HandlerView addNote(Long id, String body, User handler) {
        SpeakUpCase c = handled(id, handler);
        CaseNote n = CaseNote.builder().speakUpCase(c).author(handler).body(body.trim()).build();
        n.setCreatedBy(handler.getUsername());
        notes.save(n);
        return handlerView(c);
    }

    @Transactional
    public HandlerView messageReporter(Long id, String body, User handler) {
        SpeakUpCase c = handled(id, handler);
        requireOpen(c);
        CaseMessage m = CaseMessage.builder().speakUpCase(c).fromReporter(false).author(handler).body(body.trim()).build();
        m.setCreatedBy(handler.getUsername());
        messages.save(m);
        c.setAwaitingHandler(false);
        touch(c, handler);
        notifyReporter(c, "The handler of your case " + c.getReference() + " sent you a message.");
        return handlerView(c);
    }

    /** For 'Waiting for you': new cases to pick up, and the handler's own cases waiting for an answer. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        if (!authorities.contains(HANDLE)) return List.of();
        List<PendingAction> out = new ArrayList<>();
        long unassigned = cases.unassignedFor(user).size();
        if (unassigned > 0) out.add(PendingAction.queue("Speak up", "New grievance and whistleblowing cases to assign", HANDLER_LINK, unassigned));
        long waiting = cases.countAwaiting(user);
        if (waiting > 0) out.add(PendingAction.queue("Speak up", "Your grievance and whistleblowing cases waiting for you", HANDLER_LINK, waiting));
        return out;
    }

    // ---- rules ----

    static boolean allowed(SpeakUpStatus from, SpeakUpStatus to) {
        return switch (to) {
            case UNDER_REVIEW -> from == SpeakUpStatus.RECEIVED;
            case INVESTIGATING -> from == SpeakUpStatus.UNDER_REVIEW;
            case RESOLVED -> from == SpeakUpStatus.UNDER_REVIEW || from == SpeakUpStatus.INVESTIGATING;
            case DISMISSED -> !from.isClosed();
            case RECEIVED -> false;
        };
    }

    private SpeakUpCase newCase(SubmitRequest request, User reporter) {
        Set<User> named = new HashSet<>();
        if (request.namedUserIds() != null) {
            for (Long uid : new LinkedHashSet<>(request.namedUserIds())) {
                if (reporter != null && reporter.getId().equals(uid)) continue;
                named.add(users.findById(uid).orElseThrow(() -> new IllegalArgumentException("A named colleague was not found")));
            }
        }
        String other = request.otherPeople() == null || request.otherPeople().isBlank() ? null : request.otherPeople().trim();
        return SpeakUpCase.builder().reference(newReference(request.kind())).kind(request.kind()).category(request.category())
                .subject(request.subject().trim()).description(request.description().trim()).otherPeople(other)
                .namedPeople(named).build();
    }

    private void addReporterMessage(SpeakUpCase c, String body, String username) {
        requireOpen(c);
        CaseMessage m = CaseMessage.builder().speakUpCase(c).fromReporter(true).body(body.trim()).build();
        if (c.isAnonymous()) {
            Instant day = today();
            m.setCreatedAt(day);
            m.setUpdatedAt(day);
        } else {
            m.setCreatedBy(username);
            c.setUpdatedAt(clock.instant());
            c.setUpdatedBy(username);
        }
        messages.save(m);
        c.setAwaitingHandler(true);
        if (c.getHandler() != null) {
            notifications.notify(c.getHandler(), "New message from the reporter on case " + c.getReference() + ".", HANDLER_LINK);
        }
    }

    private SpeakUpCase unlock(String reference, String code) {
        String ref = reference == null ? "" : reference.trim().toUpperCase(Locale.ROOT);
        String given = hash(normalise(code));
        Optional<SpeakUpCase> found = cases.findByReference(ref);
        String stored = found.map(SpeakUpCase::getAccessCodeHash).orElse(null);
        if (stored == null || !found.get().isAnonymous()
                || !MessageDigest.isEqual(stored.getBytes(StandardCharsets.US_ASCII), given.getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalArgumentException(WRONG_CODE);
        }
        return found.get();
    }

    private void requireCanAssign(SpeakUpCase c, User actor) {
        boolean ok = c.getHandler() == null ? !c.names(actor) && !c.reportedBy(actor) : c.handledBy(actor);
        if (!ok) throw new AccessDeniedException("Only the assigned handler can pass this case on");
    }

    private SpeakUpCase handled(Long id, User handler) {
        SpeakUpCase c = find(id);
        if (!c.handledBy(handler)) throw new AccessDeniedException("Only the assigned handler can work on this case");
        return c;
    }

    private static void requireOpen(SpeakUpCase c) {
        if (c.getStatus().isClosed()) throw new IllegalArgumentException("This case is closed");
    }

    private SpeakUpCase find(Long id) {
        return cases.findById(id).orElseThrow(() -> new IllegalArgumentException("Case not found"));
    }

    private List<User> eligibleHandlers(SpeakUpCase c) {
        return cases.usersWithPermission(HANDLE).stream().filter(u -> !c.names(u) && !c.reportedBy(u)).toList();
    }

    private static boolean hasHandlePermission(User u) {
        return u.getRoles().stream().flatMap(r -> r.getPermissions().stream()).anyMatch(p -> HANDLE.equals(p.getName()));
    }

    private void notifyReporter(SpeakUpCase c, String message) {
        if (c.getReporter() != null) notifications.notify(c.getReporter(), message, REPORTER_LINK);
    }

    private void touch(SpeakUpCase c, User actor) {
        c.setUpdatedAt(clock.instant());
        c.setUpdatedBy(actor.getUsername());
    }

    private Instant today() {
        return clock.instant().truncatedTo(ChronoUnit.DAYS);
    }

    // ---- references and codes ----

    private String newReference(CaseKind kind) {
        String prefix = kind == CaseKind.GRIEVANCE ? "GR-" : "WB-";
        for (int i = 0; i < 20; i++) {
            String ref = prefix + randomChars(8);
            if (!cases.existsByReference(ref)) return ref;
        }
        throw new IllegalStateException("Could not pick a case reference");
    }

    /** 16 characters (80 bits) from a 32-letter alphabet, shown as four groups of four. */
    String randomCode() {
        String raw = randomChars(16);
        return raw.substring(0, 4) + "-" + raw.substring(4, 8) + "-" + raw.substring(8, 12) + "-" + raw.substring(12);
    }

    private String randomChars(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    static String normalise(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static String hash(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalise(code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- views ----

    private ReporterView reporterView(SpeakUpCase c) {
        List<MessageView> thread = messages.forCase(c).stream()
                .map(m -> new MessageView(m.getId(), m.isFromReporter(), m.isFromReporter() ? "You" : "Case handler", m.getBody(), m.getCreatedAt()))
                .toList();
        return new ReporterView(c.getId(), c.getReference(), c.getKind(), c.isAnonymous(), c.getCategory(), c.getSubject(),
                c.getDescription(), c.getStatus(), c.getHandler() != null, c.getOutcome(), c.getCreatedAt(), c.getClosedAt(), thread);
    }

    private static CaseSummary summary(SpeakUpCase c, boolean assigned) {
        return new CaseSummary(c.getId(), c.getReference(), c.getKind(), c.isAnonymous(), c.getCategory(),
                assigned ? c.getSubject() : null, c.getStatus(), c.isAwaitingHandler(), c.getCreatedAt());
    }

    private HandlerView handlerView(SpeakUpCase c) {
        String reporterName = c.isAnonymous() ? null : name(c.getReporter());
        List<MessageView> thread = messages.forCase(c).stream()
                .map(m -> new MessageView(m.getId(), m.isFromReporter(),
                        m.isFromReporter() ? (reporterName == null ? "Anonymous reporter" : reporterName) : name(m.getAuthor()),
                        m.getBody(), m.getCreatedAt()))
                .toList();
        List<NoteView> internal = notes.forCase(c).stream()
                .map(n -> new NoteView(n.getId(), name(n.getAuthor()), n.getBody(), n.getCreatedAt())).toList();
        List<PersonView> people = c.getNamedPeople().stream().map(u -> new PersonView(u.getId(), name(u)))
                .sorted(Comparator.comparing(PersonView::name)).toList();
        return new HandlerView(c.getId(), c.getReference(), c.getKind(), c.isAnonymous(), reporterName, c.getCategory(),
                c.getSubject(), c.getDescription(), c.getOtherPeople(), people, c.getStatus(),
                c.getHandler() == null ? null : name(c.getHandler()), c.getAssignedAt(), c.isAwaitingHandler(), c.getOutcome(),
                c.getCreatedAt(), c.getClosedAt(), thread, internal);
    }

    static String name(User u) {
        if (u == null) return null;
        String full = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return full.isEmpty() ? u.getUsername() : full;
    }

    private static String label(SpeakUpStatus s) {
        return s.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
