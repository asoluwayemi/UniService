package com.uniservice.declarations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.declarations.dto.DeclarationDtos.*;
import com.uniservice.declarations.entity.*;
import com.uniservice.declarations.repository.DeclarationPeriodRepository;
import com.uniservice.declarations.repository.DeclarationRepository;
import com.uniservice.declarations.service.DeclarationService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeclarationServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private DeclarationPeriodRepository periods;
    @Mock private DeclarationRepository declarations;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private NotificationService notifications;
    @Mock private AuditService audit;

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final List<Declaration> store = new ArrayList<>();
    private long nextId = 100;
    private DeclarationService service;
    private User adaUser;
    private User reviewer;
    private StaffProfile ada;
    private StaffProfile bayo;
    private DeclarationPeriod period;

    @BeforeEach
    void setUp() {
        service = new DeclarationService(periods, declarations, staffProfiles, notifications, audit, json,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "ada@uni.edu", "Ada", "Obi");
        reviewer = user(9L, "co@uni.edu", "Chidi", "Eze");
        ada = profile(10L, adaUser, "UI/1234", StaffCategory.ACADEMIC);
        bayo = profile(20L, user(12L, "bayo@uni.edu", "Bayo", "Ade"), "UI/5678", StaffCategory.NON_ACADEMIC);
        period = DeclarationPeriod.builder().title("2026 declaration").opensOn(TODAY.minusDays(10)).deadline(TODAY.plusDays(14))
                .giftThreshold(new BigDecimal("50000")).status(PeriodStatus.OPEN).openNoticeSentAt(Instant.EPOCH).build();
        period.setId(1L);

        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bayo));
        lenient().when(periods.findById(1L)).thenReturn(Optional.of(period));
        lenient().when(periods.findByStatusOrderByDeadlineAsc(PeriodStatus.OPEN)).thenAnswer(inv ->
                period.getStatus() == PeriodStatus.OPEN ? List.of(period) : List.of());
        lenient().when(periods.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // A small in-memory declarations table.
        lenient().when(declarations.save(any())).thenAnswer(inv -> {
            Declaration d = inv.getArgument(0);
            if (d.getId() == null) { d.setId(nextId++); store.add(d); }
            return d;
        });
        lenient().doAnswer(inv -> store.remove(inv.<Declaration>getArgument(0))).when(declarations).delete(any());
        lenient().when(declarations.findById(anyLong())).thenAnswer(inv ->
                store.stream().filter(d -> d.getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(declarations.findByPeriod(any())).thenAnswer(inv ->
                store.stream().filter(d -> d.getPeriod() == inv.getArgument(0)).toList());
        lenient().when(declarations.findByStaffProfile(any())).thenAnswer(inv ->
                store.stream().filter(d -> d.getStaffProfile() == inv.getArgument(0)).toList());
        lenient().when(declarations.findByPeriodAndStaffProfileOrderByVersionDesc(any(), any())).thenAnswer(inv ->
                store.stream().filter(d -> d.getPeriod() == inv.getArgument(0) && d.getStaffProfile() == inv.getArgument(1))
                        .sorted(Comparator.comparingInt(Declaration::getVersion).reversed()).toList());
    }

    // ---- staff: draft, submit, amend ----

    @Test
    void staffSaveADraftThenSubmitIt_andItBecomesReadOnly() {
        MyDeclaration draft = service.saveDraft(1L, new SaveDraft(content("First Bank")), adaUser);
        assertThat(draft.status()).isEqualTo(DeclarationStatus.DRAFT);
        assertThat(draft.editable()).isTrue();
        assertThat(draft.period().status()).isEqualTo(MyStatus.DRAFT);

        MyDeclaration done = service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);

        assertThat(done.status()).isEqualTo(DeclarationStatus.SUBMITTED);
        assertThat(done.editable()).isFalse();
        assertThat(done.version()).isEqualTo(1);
        assertThat(done.period().late()).isFalse();
        assertThat(done.content().bankAccounts()).containsExactly(new BankAccount(AccountType.SAVINGS, "First Bank"));
        assertThatThrownBy(() -> service.saveDraft(1L, new SaveDraft(content("Other Bank")), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("amendment");
        assertThatThrownBy(() -> service.submit(1L, new SubmitDeclaration(content("Other Bank"), true), adaUser))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void submittingNeedsTheConfirmation() {
        assertThatThrownBy(() -> service.submit(1L, new SubmitDeclaration(content("First Bank"), false), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("confirm");
        assertThat(store).isEmpty();
    }

    @Test
    void amendingMakesANewVersion_andKeepsTheSubmittedOneUnchanged() {
        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);
        Declaration v1 = store.get(0);
        v1.setReviewStatus(ReviewStatus.REVIEWED);

        MyDeclaration amending = service.amend(1L, adaUser);
        assertThat(amending.version()).isEqualTo(2);
        assertThat(amending.editable()).isTrue();
        assertThat(amending.period().status()).isEqualTo(MyStatus.AMENDING);
        assertThat(amending.content().bankAccounts().get(0).bankName()).isEqualTo("First Bank");

        MyDeclaration v2 = service.submit(1L, new SubmitDeclaration(content("Zenith Bank"), true), adaUser);

        assertThat(v2.version()).isEqualTo(2);
        assertThat(v1.getStatus()).isEqualTo(DeclarationStatus.SUPERSEDED);
        assertThat(v1.getContent()).contains("First Bank").doesNotContain("Zenith");
        Declaration second = store.get(1);
        assertThat(second.getReviewStatus()).isEqualTo(ReviewStatus.PENDING);
        assertThat(v2.versions()).extracting(VersionSummary::version).containsExactly(2, 1);
    }

    @Test
    void discardingAnAmendmentKeepsTheSubmittedVersion() {
        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);
        service.amend(1L, adaUser);

        MyDeclaration back = service.discardDraft(1L, adaUser);

        assertThat(back.version()).isEqualTo(1);
        assertThat(back.status()).isEqualTo(DeclarationStatus.SUBMITTED);
        assertThat(store).hasSize(1);
    }

    @Test
    void lateSubmissionsAreMarkedLate() {
        period.setDeadline(TODAY.minusDays(1));

        MyDeclaration done = service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);

        assertThat(done.period().late()).isTrue();
        assertThat(service.compliance(1L).rows()).filteredOn(r -> r.staffProfileId().equals(10L))
                .extracting(ComplianceRow::status).containsExactly(ComplianceStatus.LATE);
    }

    @Test
    void accountNumbersAreRefused() {
        assertThatThrownBy(() -> service.saveDraft(1L, new SaveDraft(content("GTBank 0123456789")), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("account numbers");
        assertThat(store).isEmpty();
    }

    @Test
    void staffOutsideThePeriodsCategoriesCannotDeclare() {
        period.setCategories(List.of(StaffCategory.NON_ACADEMIC));

        assertThatThrownBy(() -> service.saveDraft(1L, new SaveDraft(content("First Bank")), adaUser))
                .isInstanceOf(NoSuchElementException.class);
        assertThat(service.mine(adaUser)).isEmpty();
    }

    @Test
    void aClosedPeriodCannotBeDeclaredIn() {
        period.setStatus(PeriodStatus.CLOSED);
        assertThatThrownBy(() -> service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not open");
    }

    // ---- waiting for you ----

    @Test
    void anOpenDeclarationIsWaitingForTheStaffMember_untilSubmitted() {
        List<PendingAction> before = service.pendingActions(adaUser, Set.of());
        assertThat(before).hasSize(1);
        assertThat(before.get(0).title()).contains("2026 declaration");
        assertThat(before.get(0).dueDate()).isEqualTo(TODAY.plusDays(14));
        assertThat(before.get(0).link()).isEqualTo("/my-declarations");

        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);

        assertThat(service.pendingActions(adaUser, Set.of())).isEmpty();
    }

    @Test
    void reviewersSeeHowManyDeclarationsWaitForReview() {
        when(declarations.countByStatusAndReviewStatus(DeclarationStatus.SUBMITTED, ReviewStatus.PENDING)).thenReturn(3L);
        when(declarations.countByStatusAndReviewStatus(DeclarationStatus.SUBMITTED, ReviewStatus.FOLLOW_UP)).thenReturn(1L);

        List<PendingAction> items = service.pendingActions(reviewer, Set.of(DeclarationService.PERMISSION));

        assertThat(items).extracting(PendingAction::count).containsExactly(3, 1);
        assertThat(items).allMatch(a -> a.link().equals("/declarations/manage"));
    }

    // ---- compliance ----

    @Test
    void complianceListShowsWhoHasSubmitted_withoutWhatTheyDeclared() {
        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);

        Compliance c = service.compliance(1L);

        assertThat(c.rows()).extracting(ComplianceRow::staffNumber, ComplianceRow::status).containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("UI/1234", ComplianceStatus.SUBMITTED),
                org.assertj.core.groups.Tuple.tuple("UI/5678", ComplianceStatus.NOT_SUBMITTED));
        assertThat(c.period().counts().submitted()).isEqualTo(1);
        assertThat(c.period().counts().notSubmitted()).isEqualTo(1);
        assertThat(c.toString()).doesNotContain("First Bank");
    }

    @Test
    void viewingADeclarationIsAudited_andDraftsStayPrivate() {
        service.saveDraft(1L, new SaveDraft(content("First Bank")), adaUser);
        Long draftId = store.get(0).getId();
        assertThatThrownBy(() -> service.view(draftId, reviewer, "10.0.0.1")).isInstanceOf(NoSuchElementException.class);

        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);
        DeclarationView v = service.view(draftId, reviewer, "10.0.0.1");

        assertThat(v.content().bankAccounts()).hasSize(1);
        verify(audit).record(eq("co@uni.edu"), eq("READ"), contains("/api/declarations/" + draftId), eq(200), eq("10.0.0.1"));
    }

    @Test
    void reviewersMarkReviewedOrFlag_butNeverTheirOwn() {
        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);
        Long id = store.get(0).getId();

        DeclarationView flagged = service.flag(id, new FlagRequest("Ask about the land in Ibadan"), reviewer);
        assertThat(flagged.reviewStatus()).isEqualTo(ReviewStatus.FOLLOW_UP);
        assertThat(flagged.reviewedBy()).isEqualTo("Chidi Eze");

        DeclarationView reviewed = service.markReviewed(id, new ReviewRequest("Explained"), reviewer);
        assertThat(reviewed.reviewStatus()).isEqualTo(ReviewStatus.REVIEWED);

        assertThatThrownBy(() -> service.markReviewed(id, null, adaUser)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void csvExportIsAudited_andGuardsAgainstFormulas() {
        bayo.getUser().setFirstName("=cmd");
        byte[] csv = service.complianceCsv(1L, reviewer, "10.0.0.1");

        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).contains("\"Not submitted\"").contains("\"'=cmd Ade\"");
        verify(audit).record(eq("co@uni.edu"), eq("EXPORT"), contains("compliance.csv"), eq(200), eq("10.0.0.1"));
    }

    // ---- periods ----

    @Test
    void periodsNeedADeadlineAfterTheyOpen() {
        PeriodRequest bad = new PeriodRequest("2027", null, null, TODAY.plusDays(10), TODAY.plusDays(5), null);
        assertThatThrownBy(() -> service.create(bad, reviewer)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void openingAPeriodNotifiesItsAudience() {
        DeclarationPeriod draft = DeclarationPeriod.builder().title("Academic 2027").opensOn(TODAY).deadline(TODAY.plusDays(30))
                .status(PeriodStatus.DRAFT).build();
        draft.setId(2L);
        draft.setCategories(List.of(StaffCategory.ACADEMIC));
        when(periods.findById(2L)).thenReturn(Optional.of(draft));

        ManagedPeriod opened = service.open(2L, reviewer);

        assertThat(opened.status()).isEqualTo(PeriodStatus.OPEN);
        assertThat(opened.audienceLabel()).isEqualTo("Academic staff");
        verify(notifications).notify(eq(adaUser), contains("Academic 2027"), eq("/my-declarations"));
        verify(notifications, never()).notify(eq(bayo.getUser()), anyString(), anyString());
    }

    // ---- reminders ----

    @Test
    void remindersGoOnceOnEachConfiguredDay_toThoseWhoHaveNotSubmitted() {
        service.submit(1L, new SubmitDeclaration(content("First Bank"), true), adaUser);
        period.setDeadline(TODAY.plusDays(14));

        assertThat(service.sendNotices()).isEqualTo(1);
        verify(notifications).notify(eq(bayo.getUser()), contains("Reminder"), eq("/my-declarations"));
        verify(notifications, never()).notify(eq(adaUser), anyString(), anyString());
        assertThat(period.getLastReminderDays()).isEqualTo(14);

        assertThat(service.sendNotices()).isZero();

        period.setDeadline(TODAY.plusDays(3));
        assertThat(service.sendNotices()).isEqualTo(1);
        assertThat(period.getLastReminderDays()).isEqualTo(3);
    }

    @Test
    void noReminderLongBeforeTheDeadline() {
        period.setDeadline(TODAY.plusDays(40));
        assertThat(service.sendNotices()).isZero();
        verifyNoInteractions(notifications);
    }

    // ---- helpers ----

    private static DeclarationContent content(String bank) {
        return new DeclarationContent(
                List.of(new PropertyAsset(PropertyKind.LAND, "Ibadan", "Two plots", Ownership.SOLE, new BigDecimal("5000000"), 2019)),
                List.of(), List.of(), List.of(new BankAccount(AccountType.SAVINGS, bank)), List.of(),
                List.of(new OutsideInterest(InterestKind.DIRECTORSHIP, "Ada Farms Ltd", "Director", false)),
                List.of(), List.of(), List.of(), null);
    }

    private static User user(Long id, String username, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName(first);
        u.setLastName(last);
        u.setEnabled(true);
        u.setNotificationsEnabled(true);
        return u;
    }

    private static StaffProfile profile(Long id, User u, String number, StaffCategory category) {
        StaffProfile p = StaffProfile.builder().user(u).staffNumber(number).category(category)
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }
}
