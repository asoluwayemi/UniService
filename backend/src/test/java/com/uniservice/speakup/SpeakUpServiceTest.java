package com.uniservice.speakup;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.Permission;
import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.speakup.dto.SpeakUpDtos.*;
import com.uniservice.speakup.entity.*;
import com.uniservice.speakup.repository.CaseMessageRepository;
import com.uniservice.speakup.repository.CaseNoteRepository;
import com.uniservice.speakup.repository.SpeakUpCaseRepository;
import com.uniservice.speakup.service.SpeakUpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpeakUpServiceTest {

    private static final Instant NOW = LocalDate.of(2026, 12, 20).atTime(14, 37, 12).toInstant(ZoneOffset.UTC);

    @Mock private SpeakUpCaseRepository cases;
    @Mock private CaseMessageRepository messages;
    @Mock private CaseNoteRepository notes;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;
    @Mock private AuditService audit;

    private SpeakUpService service;
    private User reporter;
    private User officer;
    private User otherOfficer;
    private User bursar;
    private final List<CaseMessage> thread = new ArrayList<>();
    private final List<CaseNote> internal = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new SpeakUpService(cases, messages, notes, users, notifications, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        reporter = user(5L, "ada@uni.edu", "Ada", "Obi", false);
        officer = user(9L, "go@uni.edu", "Grace", "Okon", true);
        otherOfficer = user(10L, "go2@uni.edu", "Femi", "Lawal", true);
        bursar = user(12L, "bursar@uni.edu", "Bayo", "Ade", true);
        lenient().when(cases.save(any())).thenAnswer(inv -> {
            SpeakUpCase c = inv.getArgument(0);
            if (c.getId() == null) c.setId(100L);
            return c;
        });
        lenient().when(messages.save(any())).thenAnswer(inv -> { thread.add(inv.getArgument(0)); return inv.getArgument(0); });
        lenient().when(notes.save(any())).thenAnswer(inv -> { internal.add(inv.getArgument(0)); return inv.getArgument(0); });
        lenient().when(messages.forCase(any())).thenAnswer(inv -> List.copyOf(thread));
        lenient().when(notes.forCase(any())).thenAnswer(inv -> List.copyOf(internal));
        lenient().when(users.findById(12L)).thenReturn(Optional.of(bursar));
        lenient().when(users.findById(9L)).thenReturn(Optional.of(officer));
        lenient().when(users.findById(10L)).thenReturn(Optional.of(otherOfficer));
        lenient().when(users.findById(5L)).thenReturn(Optional.of(reporter));
        lenient().when(cases.usersWithPermission(SpeakUpService.HANDLE)).thenReturn(List.of(officer, otherOfficer, bursar));
    }

    private static User user(long id, String username, String first, String last, boolean handler) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName(first);
        u.setLastName(last);
        u.setEnabled(true);
        if (handler) {
            Permission p = new Permission();
            p.setName(SpeakUpService.HANDLE);
            Role r = new Role();
            r.setName("GRIEVANCE_OFFICER");
            r.getPermissions().add(p);
            u.getRoles().add(r);
        }
        return u;
    }

    private static SubmitRequest whistle(boolean anonymous, List<Long> named) {
        return new SubmitRequest(CaseKind.WHISTLEBLOWING, anonymous, SpeakUpCategory.FRAUD, "Payroll padding",
                "Ghost workers on the bursary payroll", null, named);
    }

    private SpeakUpCase assignedCase(User handler) {
        SpeakUpCase c = SpeakUpCase.builder().reference("GR-ABCD2345").kind(CaseKind.GRIEVANCE).category(SpeakUpCategory.PROMOTION)
                .subject("Passed over").description("I was passed over for promotion").reporter(reporter)
                .namedPeople(new HashSet<>(Set.of(bursar))).handler(handler).build();
        c.setId(1L);
        lenient().when(cases.findById(1L)).thenReturn(Optional.of(c));
        return c;
    }

    // ---- anonymity ----

    @Test
    void anonymousReportStoresNoUserIdAndOnlyAHashOfTheCode() {
        AnonymousReceipt receipt = service.submitAnonymous(whistle(true, List.of(12L)));

        ArgumentCaptor<SpeakUpCase> saved = ArgumentCaptor.forClass(SpeakUpCase.class);
        verify(cases).save(saved.capture());
        SpeakUpCase c = saved.getValue();
        assertThat(c.isAnonymous()).isTrue();
        assertThat(c.getReporter()).isNull();
        assertThat(c.getCreatedBy()).isNull();
        assertThat(c.getUpdatedBy()).isNull();
        assertThat(c.getCreatedAt()).isEqualTo(LocalDate.of(2026, 12, 20).atStartOfDay().toInstant(ZoneOffset.UTC));
        assertThat(receipt.reference()).startsWith("WB-").isEqualTo(c.getReference());
        assertThat(receipt.accessCode()).matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}");
        assertThat(c.getAccessCodeHash()).hasSize(64).doesNotContain(receipt.accessCode().replace("-", ""));
        assertThat(c.getNamedPeople()).containsExactly(bursar);
        // Neither the audit log nor a timed notification may tie the report to whoever was signed in.
        verifyNoInteractions(audit, notifications);
    }

    @Test
    void grievancesCannotBeAnonymous() {
        SubmitRequest grievance = new SubmitRequest(CaseKind.GRIEVANCE, true, SpeakUpCategory.PAY, "Pay", "Underpaid", null, null);
        assertThatThrownBy(() -> service.submitAnonymous(grievance)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.submit(grievance, reporter)).isInstanceOf(IllegalArgumentException.class);
        verify(cases, never()).save(any());
    }

    @Test
    void anonymousReporterNeedsTheRightCodeAndMessagesStayUnlinked() {
        AnonymousReceipt receipt = service.submitAnonymous(whistle(true, null));
        ArgumentCaptor<SpeakUpCase> saved = ArgumentCaptor.forClass(SpeakUpCase.class);
        verify(cases).save(saved.capture());
        SpeakUpCase c = saved.getValue();
        when(cases.findByReference(receipt.reference())).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> service.anonymousView(new AccessRequest(receipt.reference(), "AAAA-AAAA-AAAA-AAAA")))
                .isInstanceOf(IllegalArgumentException.class);
        // Lower case and missing dashes are fine.
        String typed = receipt.accessCode().toLowerCase().replace("-", "");
        ReporterView view = service.anonymousView(new AccessRequest(receipt.reference().toLowerCase(), typed));
        assertThat(view.reference()).isEqualTo(receipt.reference());

        service.messageAsAnonymous(new AnonymousMessageRequest(receipt.reference(), receipt.accessCode(), "More detail"));
        assertThat(thread).hasSize(1);
        assertThat(thread.get(0).isFromReporter()).isTrue();
        assertThat(thread.get(0).getAuthor()).isNull();
        assertThat(thread.get(0).getCreatedBy()).isNull();
        assertThat(c.isAwaitingHandler()).isTrue();
    }

    @Test
    void anonymousLookupDoesNotOpenNamedCases() {
        SpeakUpCase named = assignedCase(officer);
        when(cases.findByReference("GR-ABCD2345")).thenReturn(Optional.of(named));
        assertThatThrownBy(() -> service.anonymousView(new AccessRequest("GR-ABCD2345", "")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- named reports ----

    @Test
    void namedReportNotifiesHandlersExceptPeopleItNames() {
        service.submit(whistle(false, List.of(12L)), reporter);
        verify(notifications).notify(eq(officer), contains("whistleblowing report"), eq("/speak-up/cases"));
        verify(notifications).notify(eq(otherOfficer), anyString(), anyString());
        verify(notifications, never()).notify(eq(bursar), anyString(), anyString());
    }

    @Test
    void reporterSeesMessagesButNeverNotesOrTheHandlersName() {
        SpeakUpCase c = assignedCase(officer);
        when(cases.reportedBy(reporter)).thenReturn(List.of(c));
        service.addNote(1L, "Reporter seems credible", officer);
        service.messageReporter(1L, "Can you share dates?", officer);

        ReporterView view = service.mine(reporter).get(0);
        assertThat(view.messages()).singleElement().satisfies(m -> {
            assertThat(m.author()).isEqualTo("Case handler");
            assertThat(m.body()).isEqualTo("Can you share dates?");
        });
        assertThat(view.toString()).doesNotContain("credible").doesNotContain("Grace");
        verify(notifications).notify(eq(reporter), contains("GR-ABCD2345"), eq("/speak-up"));
    }

    @Test
    void reporterCannotWriteOnSomeoneElsesCase() {
        assignedCase(officer);
        assertThatThrownBy(() -> service.messageAsReporter(1L, "hi", otherOfficer)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- handlers ----

    @Test
    void onlyTheAssignedHandlerCanOpenACaseAndEveryOpeningIsAudited() {
        assignedCase(officer);
        assertThatThrownBy(() -> service.view(1L, otherOfficer, "10.0.0.1")).isInstanceOf(AccessDeniedException.class);
        verify(audit).record("go2@uni.edu", "VIEW", "/api/speak-up/cases/1 (refused)", 403, "10.0.0.1");

        HandlerView view = service.view(1L, officer, "10.0.0.2");
        assertThat(view.reporterName()).isEqualTo("Ada Obi");
        verify(audit).record("go@uni.edu", "VIEW", "/api/speak-up/cases/1", 200, "10.0.0.2");
    }

    @Test
    void aHandlerCannotBeGivenACaseThatNamesThem() {
        SpeakUpCase c = assignedCase(null);
        assertThatThrownBy(() -> service.assign(1L, 12L, officer)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("named");
        // The named person cannot pick it up themselves either.
        assertThatThrownBy(() -> service.assign(1L, 12L, bursar)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.handlerOptions(1L, officer)).extracting(PersonView::userId).containsExactly(9L, 10L);
        assertThat(c.getHandler()).isNull();
    }

    @Test
    void assigningNeedsTheHandlePermission() {
        assignedCase(null);
        assertThatThrownBy(() -> service.assign(1L, 5L, officer)).isInstanceOf(IllegalArgumentException.class);
        when(users.findById(20L)).thenReturn(Optional.of(user(20L, "hr@uni.edu", "Hauwa", "Bello", false)));
        assertThatThrownBy(() -> service.assign(1L, 20L, officer)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a grievance officer");
    }

    @Test
    void handlerCanPassTheCaseOnAndThenLosesAccess() {
        SpeakUpCase c = assignedCase(officer);
        assertThat(service.assign(1L, 10L, officer)).isNull();
        assertThat(c.getHandler()).isEqualTo(otherOfficer);
        verify(notifications).notify(eq(otherOfficer), contains("assigned to you"), anyString());
        assertThatThrownBy(() -> service.view(1L, officer, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.assign(1L, 9L, officer)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void statusFollowsTheFlowAndClosingNeedsAnOutcome() {
        SpeakUpCase c = assignedCase(officer);
        assertThatThrownBy(() -> service.changeStatus(1L, new StatusRequest(SpeakUpStatus.INVESTIGATING, null), officer))
                .isInstanceOf(IllegalArgumentException.class);
        service.changeStatus(1L, new StatusRequest(SpeakUpStatus.UNDER_REVIEW, null), officer);
        service.changeStatus(1L, new StatusRequest(SpeakUpStatus.INVESTIGATING, null), officer);
        assertThatThrownBy(() -> service.changeStatus(1L, new StatusRequest(SpeakUpStatus.RESOLVED, " "), officer))
                .hasMessageContaining("outcome");
        HandlerView closed = service.changeStatus(1L, new StatusRequest(SpeakUpStatus.RESOLVED, "Promotion reviewed"), officer);
        assertThat(closed.status()).isEqualTo(SpeakUpStatus.RESOLVED);
        assertThat(c.getClosedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.messageReporter(1L, "late", officer)).hasMessageContaining("closed");
        assertThatThrownBy(() -> service.changeStatus(1L, new StatusRequest(SpeakUpStatus.UNDER_REVIEW, null), otherOfficer))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void queueHidesTheSubjectOfUnassignedCasesAndIsAudited() {
        SpeakUpCase mine = assignedCase(officer);
        SpeakUpCase open = SpeakUpCase.builder().reference("WB-ZZZZ2345").kind(CaseKind.WHISTLEBLOWING).anonymous(true)
                .category(SpeakUpCategory.FRAUD).subject("Secret").description("x").build();
        open.setId(2L);
        when(cases.handledBy(officer)).thenReturn(List.of(mine));
        when(cases.unassignedFor(officer)).thenReturn(List.of(open));
        HandlerQueue q = service.queue(officer, "10.0.0.3");
        assertThat(q.mine()).singleElement().satisfies(s -> assertThat(s.subject()).isEqualTo("Passed over"));
        assertThat(q.unassigned()).singleElement().satisfies(s -> assertThat(s.subject()).isNull());
        verify(audit).record("go@uni.edu", "LIST", "/api/speak-up/cases", 200, "10.0.0.3");
    }

    @Test
    void waitingForYouCountsNewCasesAndRepliesForHandlersOnly() {
        assertThat(service.pendingActions(reporter, Set.of("STAFF_READ"))).isEmpty();
        when(cases.unassignedFor(officer)).thenReturn(List.of(new SpeakUpCase(), new SpeakUpCase()));
        when(cases.countAwaiting(officer)).thenReturn(1L);
        List<PendingAction> actions = service.pendingActions(officer, Set.of(SpeakUpService.HANDLE));
        assertThat(actions).extracting(PendingAction::count).containsExactly(2, 1);
        assertThat(actions).allSatisfy(a -> assertThat(a.link()).isEqualTo("/speak-up/cases"));
    }
}
