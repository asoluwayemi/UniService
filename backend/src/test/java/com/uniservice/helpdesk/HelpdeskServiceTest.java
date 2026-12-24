package com.uniservice.helpdesk;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.helpdesk.dto.HelpdeskDtos.*;
import com.uniservice.helpdesk.entity.*;
import com.uniservice.helpdesk.repository.HelpdeskMessageRepository;
import com.uniservice.helpdesk.repository.HelpdeskServiceTargetRepository;
import com.uniservice.helpdesk.repository.HelpdeskTicketRepository;
import com.uniservice.helpdesk.service.HelpdeskService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HelpdeskServiceTest {

    /** A Thursday. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
    private static final Instant NOW = TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC);

    @Mock private HelpdeskTicketRepository tickets;
    @Mock private HelpdeskMessageRepository messages;
    @Mock private HelpdeskServiceTargetRepository targets;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private User adaUser;
    private User officer;
    private User otherOfficer;
    private StaffProfile ada;

    @BeforeEach
    void setUp() {
        adaUser = user(5L, "Ada", "Obi");
        officer = user(9L, "Hauwa", "Bello");
        otherOfficer = user(10L, "Kunle", "Ade");
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").build();
        ada.setId(10L);
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(tickets.nextSerial()).thenReturn(12L);
        lenient().when(tickets.save(any())).thenAnswer(inv -> {
            HelpdeskTicket t = inv.getArgument(0);
            if (t.getId() == null) t.setId(70L);
            return t;
        });
        lenient().when(targets.findByCategory(any())).thenReturn(Optional.empty());
        lenient().when(targets.findByCategory(HelpdeskCategory.PAYSLIP_SALARY)).thenReturn(Optional.of(
                HelpdeskServiceTarget.builder().category(HelpdeskCategory.PAYSLIP_SALARY).firstReplyDays(2).resolutionDays(5).build()));
        lenient().when(tickets.findEnabledUsersWithPermission("HELPDESK_MANAGE")).thenReturn(List.of(officer, otherOfficer, adaUser));
    }

    private HelpdeskService service(Instant at) {
        return new HelpdeskService(tickets, messages, targets, staffProfiles, storage, notifications, Clock.fixed(at, ZoneOffset.UTC));
    }

    private HelpdeskService service() { return service(NOW); }

    // ---- raising a ticket ----

    @Test
    void aNewTicketGetsAYearReferenceAndTargetsInWorkingDays() {
        TicketDetail d = service().create(adaUser, new TicketInput(HelpdeskCategory.PAYSLIP_SALARY, " Missing allowance ", "My December pay is short"), null);

        TicketSummary t = d.ticket();
        assertThat(t.reference()).isEqualTo("HD-2026-00012");
        assertThat(t.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(t.priority()).isEqualTo(TicketPriority.NORMAL);
        assertThat(t.subject()).isEqualTo("Missing allowance");
        // Thursday + 2 working days skips the weekend: Monday 28th; + 5 working days: Thursday 31st.
        assertThat(t.firstReplyDue()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(t.resolutionDue()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(d.messages()).singleElement().satisfies(m -> {
            assertThat(m.body()).isEqualTo("My December pay is short");
            assertThat(m.fromHr()).isFalse();
        });
    }

    @Test
    void referencesArePaddedToFiveDigits() {
        when(tickets.nextSerial()).thenReturn(3L);
        TicketDetail d = service().create(adaUser, new TicketInput(HelpdeskCategory.OTHER, "Question", "Hello"), null);
        assertThat(d.ticket().reference()).isEqualTo("HD-2026-00003");
    }

    @Test
    void anAttachmentIsKeptInDocumentStorage() {
        MockMultipartFile file = new MockMultipartFile("file", "payslip.pdf", "application/pdf", new byte[]{1});
        StoredDocument stored = StoredDocument.builder().originalFilename("payslip.pdf").sizeBytes(1).build();
        when(storage.store(file, adaUser)).thenReturn(stored);

        TicketDetail d = service().create(adaUser, new TicketInput(HelpdeskCategory.PAYSLIP_SALARY, "Pay", "See attached"), file);

        assertThat(d.messages().get(0).attachment().fileName()).isEqualTo("payslip.pdf");
    }

    @Test
    void workingDaysSkipWeekends() {
        assertThat(HelpdeskService.addWorkingDays(LocalDate.of(2026, 12, 25), 1)).isEqualTo(LocalDate.of(2026, 12, 28)); // Fri -> Mon
        assertThat(HelpdeskService.addWorkingDays(LocalDate.of(2026, 12, 26), 2)).isEqualTo(LocalDate.of(2026, 12, 29)); // Sat -> Tue
    }

    // ---- internal notes ----

    @Test
    void staffNeverSeeInternalNotesButHrDoes() {
        HelpdeskTicket t = ticket(TicketStatus.IN_PROGRESS);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        service().note(70L, officer, "Payroll says the allowance was keyed late", null);
        service().hrReply(70L, officer, "We are looking into it", false, null);

        assertThat(service().myTicket(70L, adaUser).messages()).extracting(MessageView::body)
                .containsExactly("Please help", "We are looking into it");
        assertThat(service().manageTicket(70L, officer).messages()).extracting(MessageView::body)
                .containsExactly("Please help", "Payroll says the allowance was keyed late", "We are looking into it");
        // A note does not notify the staff member; only the reply does.
        verify(notifications, times(1)).notify(eq(adaUser), anyString(), eq("/my-hr-requests"));
    }

    @Test
    void anHrOfficerCannotHandleTheirOwnTicketOrSeeItsNotes() {
        HelpdeskTicket t = ticket(TicketStatus.OPEN);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));
        HelpdeskService s = service();

        assertThatThrownBy(() -> s.manageTicket(70L, adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> s.note(70L, adaUser, "x", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> s.assign(70L, 5L, officer)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anotherStaffMemberCannotOpenTheTicket() {
        when(tickets.findById(70L)).thenReturn(Optional.of(ticket(TicketStatus.OPEN)));
        assertThatThrownBy(() -> service().myTicket(70L, otherOfficer)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void theOwnerCannotDownloadAnAttachmentOnAnInternalNote() {
        HelpdeskTicket t = ticket(TicketStatus.IN_PROGRESS);
        HelpdeskMessage note = HelpdeskMessage.builder().ticket(t).authorName("Hauwa Bello").fromHr(true).internal(true).body("n")
                .attachment(StoredDocument.builder().originalFilename("memo.pdf").build()).build();
        note.setId(81L);
        when(messages.findById(81L)).thenReturn(Optional.of(note));

        assertThatThrownBy(() -> service().attachment(81L, adaUser, false)).isInstanceOf(NoSuchElementException.class);
        assertThat(service().attachment(81L, officer, true).getOriginalFilename()).isEqualTo("memo.pdf");
    }

    // ---- status rules ----

    @Test
    void assigningAnOpenTicketStartsWorkAndTellsTheOfficer() {
        HelpdeskTicket t = ticket(TicketStatus.OPEN);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        TicketDetail d = service().assign(70L, 10L, officer);

        assertThat(d.ticket().status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(d.ticket().assigneeName()).isEqualTo("Kunle Ade");
        verify(notifications).notify(eq(otherOfficer), contains("assigned you HD-2026-00012"), eq("/helpdesk"));
    }

    @Test
    void onlyHelpdeskOfficersCanBeAssigned() {
        when(tickets.findById(70L)).thenReturn(Optional.of(ticket(TicketStatus.OPEN)));
        assertThatThrownBy(() -> service().assign(70L, 99L, officer)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aReplyWaitingOnStaffGoesBackToHrWhenTheyAnswer() {
        HelpdeskTicket t = ticket(TicketStatus.IN_PROGRESS);
        t.setAssignee(officer);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        TicketDetail asked = service().hrReply(70L, officer, "Send your bank letter", true, null);
        assertThat(asked.ticket().status()).isEqualTo(TicketStatus.WAITING_ON_STAFF);
        assertThat(asked.ticket().firstRepliedAt()).isEqualTo(NOW);
        verify(notifications).notify(eq(adaUser), contains("HR is waiting for your reply"), eq("/my-hr-requests"));

        TicketDetail answered = service().staffReply(70L, adaUser, "Attached", null);
        assertThat(answered.ticket().status()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(notifications).notify(eq(officer), contains("replied on HD-2026-00012"), eq("/helpdesk"));
    }

    @Test
    void resolvingNeedsAMessageAndTellsTheStaffMember() {
        HelpdeskTicket t = ticket(TicketStatus.IN_PROGRESS);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        assertThatThrownBy(() -> service().resolve(70L, officer, " ")).isInstanceOf(IllegalArgumentException.class);
        TicketDetail d = service().resolve(70L, officer, "Arrears paid with January salary");

        assertThat(d.ticket().status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(d.ticket().reopenUntil()).isEqualTo(TODAY.plusDays(7));
        assertThat(d.canReopen()).isTrue();
        verify(notifications).notify(eq(adaUser), contains("reopen it within 7 days"), eq("/my-hr-requests"));
    }

    @Test
    void hrCannotReplyToAResolvedTicketButCanStillAddANote() {
        HelpdeskTicket t = resolved(NOW.minus(Duration.ofDays(1)));
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        assertThatThrownBy(() -> service().hrReply(70L, officer, "More", false, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(service().note(70L, officer, "Filed", null).messages()).hasSize(3);
    }

    @Test
    void staffCanConfirmAResolution() {
        when(tickets.findById(70L)).thenReturn(Optional.of(resolved(NOW.minus(Duration.ofDays(2)))));

        TicketDetail d = service().confirm(70L, adaUser);

        assertThat(d.ticket().status()).isEqualTo(TicketStatus.CLOSED);
        assertThat(d.ticket().autoClosed()).isFalse();
    }

    @Test
    void staffCanReopenWithinSevenDaysWithAReason() {
        HelpdeskTicket t = resolved(NOW.minus(Duration.ofDays(6)));
        t.setAssignee(officer);
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        assertThatThrownBy(() -> service().reopen(70L, adaUser, "")).isInstanceOf(IllegalArgumentException.class);
        TicketDetail d = service().reopen(70L, adaUser, "Still not paid");

        assertThat(d.ticket().status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(d.ticket().resolvedAt()).isNull();
        assertThat(t.getReopenCount()).isEqualTo(1);
        assertThat(d.messages().get(d.messages().size() - 1).body()).isEqualTo("Reopened: Still not paid");
    }

    @Test
    void afterSevenDaysTheTicketCountsAsClosedAndCannotBeReopened() {
        HelpdeskTicket t = resolved(NOW.minus(Duration.ofDays(8)));
        when(tickets.findById(70L)).thenReturn(Optional.of(t));

        assertThatThrownBy(() -> service().reopen(70L, adaUser, "Still not paid"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("closed");
        assertThat(t.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(t.isAutoClosed()).isTrue();
    }

    @Test
    void staffCannotReplyToAClosedTicket() {
        when(tickets.findById(70L)).thenReturn(Optional.of(ticket(TicketStatus.CLOSED)));
        assertThatThrownBy(() -> service().staffReply(70L, adaUser, "Hello", null)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- auto-close ----

    @Test
    void autoCloseClosesResolvedTicketsPastTheReopenWindow() {
        HelpdeskTicket old = resolved(NOW.minus(Duration.ofDays(8)));
        when(tickets.findByStatusAndResolvedAtBefore(TicketStatus.RESOLVED, NOW.minus(Duration.ofDays(7)))).thenReturn(List.of(old));

        int closed = service().autoClose();

        assertThat(closed).isEqualTo(1);
        assertThat(old.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(old.isAutoClosed()).isTrue();
        assertThat(old.getClosedAt()).isEqualTo(NOW);
        verify(notifications).notify(eq(adaUser), contains("has been closed"), eq("/my-hr-requests"));
    }

    // ---- overdue ----

    @Test
    void aTicketWithNoReplyPastItsTargetIsOverdue() {
        HelpdeskTicket late = ticket(TicketStatus.OPEN);
        late.setFirstReplyDue(TODAY.minusDays(1));
        HelpdeskTicket onTime = ticket(TicketStatus.OPEN);
        onTime.setId(71L);
        when(tickets.findTop2000ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(onTime, late));

        List<TicketSummary> all = service().queue(officer, null, null, null, false, false);
        assertThat(all.get(0).id()).isEqualTo(70L); // overdue first
        assertThat(all.get(0).firstReplyOverdue()).isTrue();
        assertThat(service().queue(officer, null, null, null, false, true)).extracting(TicketSummary::id).containsExactly(70L);
    }

    @Test
    void waitingOnStaffPausesTheResolutionTargetAndResolvedTicketsAreNeverOverdue() {
        HelpdeskTicket waiting = ticket(TicketStatus.WAITING_ON_STAFF);
        waiting.setFirstRepliedAt(NOW.minus(Duration.ofDays(10)));
        waiting.setResolutionDue(TODAY.minusDays(3));
        HelpdeskTicket done = resolved(NOW.minus(Duration.ofDays(1)));
        done.setResolutionDue(TODAY.minusDays(3));
        done.setFirstReplyDue(TODAY.minusDays(3));
        when(tickets.findTop2000ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(waiting, done));

        assertThat(service().queue(officer, null, null, null, false, false)).noneMatch(TicketSummary::overdue);
    }

    @Test
    void theQueueFiltersByStatusCategoryAndAssigneeAndLeavesOutTheOfficersOwnTickets() {
        HelpdeskTicket mine = ticket(TicketStatus.OPEN);
        HelpdeskTicket leave = otherStaffTicket(72L, HelpdeskCategory.LEAVE);
        leave.setAssignee(otherOfficer);
        when(tickets.findTop2000ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(mine, leave));

        assertThat(service().queue(adaUser, null, null, null, false, false)).extracting(TicketSummary::id).containsExactly(72L);
        assertThat(service().queue(officer, null, HelpdeskCategory.LEAVE, null, false, false)).extracting(TicketSummary::id).containsExactly(72L);
        assertThat(service().queue(officer, null, null, 10L, false, false)).extracting(TicketSummary::id).containsExactly(72L);
        assertThat(service().queue(officer, null, null, null, true, false)).extracting(TicketSummary::id).containsExactly(70L);
        assertThat(service().queue(officer, TicketStatus.CLOSED, null, null, false, false)).isEmpty();
    }

    @Test
    void overdueAndUnassignedTicketsAreCountedForHrAndWaitingTicketsForStaff() {
        HelpdeskTicket late = otherStaffTicket(72L, HelpdeskCategory.LEAVE);
        late.setFirstReplyDue(TODAY.minusDays(1));
        HelpdeskTicket mineToAnswer = otherStaffTicket(73L, HelpdeskCategory.OTHER);
        mineToAnswer.setStatus(TicketStatus.IN_PROGRESS);
        mineToAnswer.setAssignee(officer);
        when(tickets.findByStatusInOrderByCreatedAtAsc(anyCollection())).thenReturn(List.of(late, mineToAnswer));

        List<PendingAction> hr = service().pendingActions(officer, Set.of("HELPDESK_MANAGE"));
        assertThat(hr).extracting(PendingAction::title, PendingAction::count).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Overdue helpdesk tickets", 1),
                org.assertj.core.groups.Tuple.tuple("Helpdesk tickets to assign", 1),
                org.assertj.core.groups.Tuple.tuple("Helpdesk tickets assigned to you", 1));
        assertThat(hr.get(0).overdue()).isTrue();

        HelpdeskTicket waiting = ticket(TicketStatus.WAITING_ON_STAFF);
        when(tickets.findByStaffProfileOrderByCreatedAtDescIdDesc(ada)).thenReturn(List.of(waiting));
        assertThat(service().pendingActions(adaUser, Set.of())).singleElement()
                .satisfies(a -> assertThat(a.title()).isEqualTo("Reply to HR: Pay query"));
    }

    // ---- report ----

    @Test
    void theReportCountsByMonthAndCategoryAndAveragesTimes() {
        HelpdeskTicket a = otherStaffTicket(72L, HelpdeskCategory.LEAVE);
        a.setCreatedAt(Instant.parse("2026-11-02T09:00:00Z"));
        a.setFirstReplyDue(LocalDate.of(2026, 11, 3));
        a.setFirstRepliedAt(Instant.parse("2026-11-02T13:00:00Z")); // 4 h, on time
        a.setResolvedAt(Instant.parse("2026-11-04T09:00:00Z"));     // 48 h
        HelpdeskTicket b = otherStaffTicket(73L, HelpdeskCategory.LEAVE);
        b.setCreatedAt(Instant.parse("2026-12-01T09:00:00Z"));
        b.setFirstReplyDue(LocalDate.of(2026, 12, 2));
        b.setFirstRepliedAt(Instant.parse("2026-12-04T09:00:00Z")); // 72 h, late
        HelpdeskTicket c = otherStaffTicket(74L, HelpdeskCategory.PAYSLIP_SALARY);
        c.setCreatedAt(Instant.parse("2026-12-03T09:00:00Z"));
        when(tickets.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(any(), any())).thenReturn(List.of(a, b, c));

        Report r = service().report(null, null);

        assertThat(r.from()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(r.tickets()).isEqualTo(3);
        assertThat(r.byMonth()).containsExactly(
                new MonthCount("2026-11", HelpdeskCategory.LEAVE, 1),
                new MonthCount("2026-12", HelpdeskCategory.PAYSLIP_SALARY, 1),
                new MonthCount("2026-12", HelpdeskCategory.LEAVE, 1));
        assertThat(r.averageFirstReplyHours()).isEqualTo(38.0);
        assertThat(r.averageResolutionHours()).isEqualTo(48.0);
        CategoryStats leave = r.byCategory().stream().filter(s -> s.category() == HelpdeskCategory.LEAVE).findFirst().orElseThrow();
        assertThat(leave.tickets()).isEqualTo(2);
        assertThat(leave.firstReplyTargetMetPercent()).isEqualTo(50);
    }

    @Test
    void targetsCannotPutResolutionBeforeTheFirstReply() {
        assertThatThrownBy(() -> service().updateTargets(List.of(new TargetInput(HelpdeskCategory.LEAVE, 3, 2))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- fixtures ----

    private HelpdeskTicket ticket(TicketStatus status) {
        HelpdeskTicket t = HelpdeskTicket.builder().reference("HD-2026-00012").staffProfile(ada)
                .category(HelpdeskCategory.PAYSLIP_SALARY).subject("Pay query").status(status)
                .firstReplyDue(TODAY.plusDays(2)).resolutionDue(TODAY.plusDays(5)).build();
        t.setId(70L);
        t.setCreatedAt(NOW.minus(Duration.ofHours(2)));
        HelpdeskMessage first = HelpdeskMessage.builder().author(adaUser).authorName("Ada Obi").body("Please help").build();
        first.setId(80L);
        t.addMessage(first);
        return t;
    }

    private HelpdeskTicket resolved(Instant at) {
        HelpdeskTicket t = ticket(TicketStatus.RESOLVED);
        t.setFirstRepliedAt(at);
        t.setResolvedAt(at);
        t.addMessage(HelpdeskMessage.builder().author(officer).authorName("Hauwa Bello").fromHr(true).body("Done").build());
        return t;
    }

    private HelpdeskTicket otherStaffTicket(Long id, HelpdeskCategory category) {
        User bayo = user(20L + id, "Bayo", "Bello");
        StaffProfile p = StaffProfile.builder().user(bayo).staffNumber("UI/" + id).build();
        p.setId(id + 100);
        HelpdeskTicket t = HelpdeskTicket.builder().reference("HD-2026-000" + id).staffProfile(p).category(category)
                .subject("Question " + id).status(TicketStatus.OPEN)
                .firstReplyDue(TODAY.plusDays(2)).resolutionDue(TODAY.plusDays(5)).build();
        t.setId(id);
        t.setCreatedAt(NOW.minus(Duration.ofHours(id)));
        return t;
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        return u;
    }
}
