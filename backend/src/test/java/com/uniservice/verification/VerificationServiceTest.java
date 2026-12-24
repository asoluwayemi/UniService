package com.uniservice.verification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.payroll.dto.PayrollDtos.GenerateRunRequest;
import com.uniservice.payroll.dto.PayrollDtos.PayrollRunResponse;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.SalaryScale;
import com.uniservice.payroll.repository.*;
import com.uniservice.payroll.service.PayrollService;
import com.uniservice.profilechange.dto.ProfileChangeDtos.ChangeRequestResponse;
import com.uniservice.profilechange.dto.ProfileChangeDtos.CreateChangeRequest;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.service.ProfileChangeService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.verification.dto.VerificationDtos.*;
import com.uniservice.verification.entity.*;
import com.uniservice.verification.repository.SalaryHoldRepository;
import com.uniservice.verification.repository.VerificationExerciseRepository;
import com.uniservice.verification.repository.VerificationSubmissionRepository;
import com.uniservice.verification.service.SalaryHoldPayrollCheck;
import com.uniservice.verification.service.VerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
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
@MockitoSettings(strictness = Strictness.LENIENT)
class VerificationServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Mock private VerificationExerciseRepository exercises;
    @Mock private VerificationSubmissionRepository submissions;
    @Mock private SalaryHoldRepository holds;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private StaffDocumentRepository documents;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private ProfileChangeService profileChanges;
    @Mock private NotificationService notifications;

    private Clock clock;
    private VerificationService service;

    private OrgUnit faculty, department, registry;
    private StaffProfile ada, bola, chidi, dayo;
    private User hr;
    private final List<VerificationSubmission> savedSubmissions = new ArrayList<>();
    private final List<SalaryHold> savedHolds = new ArrayList<>();
    private long nextId = 500;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new VerificationService(exercises, submissions, holds, staffProfiles, documents, orgUnits,
                profileChanges, notifications, new ObjectMapper(), clock);

        faculty = unit(1L, "Faculty of Science", "FSC", null);
        department = unit(2L, "Department of Physics", "PHY", faculty);
        registry = unit(3L, "Registry", "REG", null);
        ada = staff(10L, "Ada", "Obi", "UNI/001", department, StaffCategory.ACADEMIC);
        bola = staff(11L, "Bola", "Ade", "UNI/002", registry, StaffCategory.NON_ACADEMIC);
        chidi = staff(12L, "Chidi", "Eze", "UNI/003", faculty, StaffCategory.NON_ACADEMIC);
        dayo = staff(13L, "Dayo", "Lawal", "UNI/004", registry, StaffCategory.ACADEMIC);
        dayo.setEmploymentStatus(EmploymentStatus.SEPARATED);
        hr = user(99L, "hr", "Hana", "Officer");

        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bola, chidi));
        for (StaffProfile p : List.of(ada, bola, chidi, dayo)) {
            when(staffProfiles.findByUser(p.getUser())).thenReturn(Optional.of(p));
            when(staffProfiles.findById(p.getId())).thenReturn(Optional.of(p));
        }

        // In-memory submissions and holds, so the service sees what it saved.
        when(submissions.save(any(VerificationSubmission.class))).thenAnswer(inv -> {
            VerificationSubmission s = inv.getArgument(0);
            if (s.getId() == null) { s.setId(nextId++); savedSubmissions.add(s); }
            return s;
        });
        when(submissions.findByExercise(any())).thenAnswer(inv -> savedSubmissions.stream()
                .filter(s -> s.getExercise() == inv.getArgument(0)).toList());
        when(submissions.findByStaffProfile(any())).thenAnswer(inv -> savedSubmissions.stream()
                .filter(s -> s.getStaffProfile() == inv.getArgument(0)).toList());
        when(submissions.findByExerciseAndStaffProfile(any(), any())).thenAnswer(inv -> savedSubmissions.stream()
                .filter(s -> s.getExercise() == inv.getArgument(0) && s.getStaffProfile() == inv.getArgument(1)).findFirst());
        when(submissions.findById(anyLong())).thenAnswer(inv -> savedSubmissions.stream()
                .filter(s -> s.getId().equals(inv.getArgument(0))).findFirst());
        when(holds.save(any(SalaryHold.class))).thenAnswer(inv -> {
            SalaryHold h = inv.getArgument(0);
            if (h.getId() == null) { h.setId(nextId++); savedHolds.add(h); }
            return h;
        });
        when(holds.findFirstByStaffProfileAndLiftedAtIsNull(any())).thenAnswer(inv -> savedHolds.stream()
                .filter(h -> h.getStaffProfile() == inv.getArgument(0) && h.getLiftedAt() == null).findFirst());
        when(holds.findByLiftedAtIsNullOrderByPlacedAtAsc()).thenAnswer(inv -> savedHolds.stream()
                .filter(h -> h.getLiftedAt() == null).toList());
        when(holds.findById(anyLong())).thenAnswer(inv -> savedHolds.stream()
                .filter(h -> h.getId().equals(inv.getArgument(0))).findFirst());
        when(exercises.save(any(VerificationExercise.class))).thenAnswer(inv -> {
            VerificationExercise e = inv.getArgument(0);
            if (e.getId() == null) e.setId(nextId++);
            return e;
        });
        when(profileChanges.currentValues(any(), any())).thenAnswer(inv -> currentValues(inv.getArgument(0), inv.getArgument(1)));
    }

    // ---- audience ----

    @Test
    void wholeUniversityExerciseReachesEveryServingStaffMemberButNotTheSeparated() {
        VerificationExercise e = openExercise(null, Set.of());

        Progress p = service.progress(e.getId());

        assertThat(p.rows()).extracting(SubmissionRow::staffNumber).containsExactlyInAnyOrder("UNI/001", "UNI/002", "UNI/003");
        assertThat(p.exercise().counts().notYet()).isEqualTo(3);
        assertThat(service.mine(dayo.getUser())).isEmpty();
    }

    @Test
    void unitAudienceIncludesSubUnitsAndCategoryNarrowsIt() {
        VerificationExercise science = openExercise(null, Set.of(faculty));
        assertThat(service.progress(science.getId()).rows()).extracting(SubmissionRow::staffNumber)
                .containsExactlyInAnyOrder("UNI/001", "UNI/003");

        VerificationExercise scienceNonAcademic = openExercise(StaffCategory.NON_ACADEMIC, Set.of(faculty));
        assertThat(service.progress(scienceNonAcademic.getId()).rows()).extracting(SubmissionRow::staffNumber)
                .containsExactly("UNI/003");
        assertThat(service.mine(ada.getUser())).extracting(MyExercise::id).containsExactly(science.getId());
        assertThatThrownBy(() -> service.form(scienceNonAcademic.getId(), ada.getUser())).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void progressIsGroupedPerUnit() {
        VerificationExercise e = openExercise(null, Set.of());
        submit(e, ada, Map.of());
        VerificationSubmission bolas = submit(e, bola, Map.of());
        service.query(bolas.getId(), new QueryRequest("Your account name does not match the bank letter"), hr);

        Progress p = service.progress(e.getId());

        Map<String, Counts> byUnit = new HashMap<>();
        p.units().forEach(u -> byUnit.put(u.unitName(), u.counts()));
        assertThat(byUnit.get("Department of Physics").awaitingReview()).isEqualTo(1);
        assertThat(byUnit.get("Registry").queried()).isEqualTo(1);
        assertThat(byUnit.get("Faculty of Science").notYet()).isEqualTo(1);
        assertThat(p.exercise().counts()).isEqualTo(new Counts(3, 0, 1, 1, 1));
    }

    // ---- staff submission ----

    @Test
    void correctionsBecomeProfileChangeRequestsAndMissingDocumentsAreRecorded() {
        VerificationExercise e = openExercise(null, Set.of());
        e.setRequiredDocumentTypes(List.of(DocumentType.APPOINTMENT_LETTER, DocumentType.IDENTIFICATION));
        StaffDocument letter = StaffDocument.builder().staffProfile(ada).docType(DocumentType.APPOINTMENT_LETTER).title("Letter").build();
        when(documents.findByStaffProfileOrderByCreatedAtDesc(ada)).thenReturn(List.of(letter));
        when(profileChanges.create(eq(ada.getUser()), any())).thenAnswer(inv -> changeResponse(77L, inv.getArgument(1)));

        VerificationForm form = service.form(e.getId(), ada.getUser());
        assertThat(form.details()).extracting(DetailGroup::changeType).contains(ChangeType.LEGAL_NAME, ChangeType.STAFF_NUMBER,
                ChangeType.GRADE_STEP, ChangeType.ORG_UNIT, ChangeType.BANK_DETAILS, ChangeType.DATE_OF_BIRTH, ChangeType.FIRST_APPOINTMENT);
        assertThat(form.documents()).extracting(DocumentCheck::onFile).containsExactly(true, false);

        MyExercise result = service.submit(e.getId(),
                new SubmitRequest(Map.of(ChangeType.GRADE_STEP, Map.of("gradeStep", "4")), true, "Promoted last month"), ada.getUser());

        ArgumentCaptor<CreateChangeRequest> req = ArgumentCaptor.forClass(CreateChangeRequest.class);
        verify(profileChanges).create(eq(ada.getUser()), req.capture());
        assertThat(req.getValue().changeType()).isEqualTo(ChangeType.GRADE_STEP);
        assertThat(req.getValue().values()).containsEntry("gradeLevel", "8").containsEntry("gradeStep", "4");
        assertThat(req.getValue().reason()).contains("staff verification").contains("Promoted last month");
        assertThat(result.status()).isEqualTo(RowStatus.SUBMITTED);
        // The record itself is not touched: only the change request carries the correction.
        assertThat(ada.getGradeStep()).isEqualTo(3);

        SubmissionRow row = service.progress(e.getId()).rows().stream().filter(r -> r.staffProfileId().equals(10L)).findFirst().orElseThrow();
        assertThat(row.changeRequestIds()).containsExactly(77L);
        assertThat(row.missingDocuments()).containsExactly(DocumentType.IDENTIFICATION);
        assertThat(row.corrections()).singleElement().asString().contains("Grade level and step");
    }

    @Test
    void submissionNeedsDocumentConfirmationAndCannotBeRepeated() {
        VerificationExercise e = openExercise(null, Set.of());
        assertThatThrownBy(() -> service.submit(e.getId(), new SubmitRequest(Map.of(), false, null), ada.getUser()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("documents");

        submit(e, ada, Map.of());
        assertThatThrownBy(() -> submit(e, ada, Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already submitted");
    }

    @Test
    void aDetailWithAChangeAlreadyPendingCannotBeCorrectedAgain() {
        VerificationExercise e = openExercise(null, Set.of());
        when(profileChanges.hasPending(ada, ChangeType.BANK_DETAILS)).thenReturn(true);

        assertThatThrownBy(() -> submit(e, ada, Map.of(ChangeType.BANK_DETAILS, Map.of("bankAccountNumber", "0123456789"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already waiting for HR");
        verify(profileChanges, never()).create(any(), any());
    }

    @Test
    void openExerciseIsWaitingForStaffUntilTheySubmit() {
        VerificationExercise e = openExercise(null, Set.of());
        assertThat(service.pendingActions(ada.getUser(), Set.of())).extracting(PendingAction::title)
                .containsExactly("Verify your details: Headcount 2026");

        submit(e, ada, Map.of());

        assertThat(service.pendingActions(ada.getUser(), Set.of())).isEmpty();
        assertThat(service.pendingActions(hr, Set.of(VerificationService.MANAGE))).extracting(PendingAction::count).containsExactly(1);
    }

    // ---- query / accept ----

    @Test
    void hrQueriesASubmissionAndTheStaffMemberResubmits() {
        VerificationExercise e = openExercise(null, Set.of());
        VerificationSubmission s = submit(e, ada, Map.of());

        assertThatThrownBy(() -> service.query(s.getId(), new QueryRequest(" "), hr)).isInstanceOf(IllegalArgumentException.class);
        service.query(s.getId(), new QueryRequest("Upload your appointment letter"), hr);

        assertThat(s.getStatus()).isEqualTo(SubmissionStatus.QUERIED);
        verify(notifications).notify(eq(ada.getUser()), contains("Upload your appointment letter"), eq("/verification"));
        assertThat(service.pendingActions(ada.getUser(), Set.of())).extracting(PendingAction::title)
                .containsExactly("HR queried your verification: Headcount 2026");
        assertThat(service.mine(ada.getUser()).get(0).queryNote()).isEqualTo("Upload your appointment letter");

        submit(e, ada, Map.of());
        assertThat(s.getStatus()).isEqualTo(SubmissionStatus.SUBMITTED);
        assertThat(s.getQueryNote()).isNull();
        assertThat(savedSubmissions).hasSize(1);
    }

    @Test
    void hrAcceptsASubmissionButNotTheirOwnAndNotTwice() {
        VerificationExercise e = openExercise(null, Set.of());
        VerificationSubmission s = submit(e, ada, Map.of());

        assertThatThrownBy(() -> service.accept(s.getId(), new AcceptRequest(null), ada.getUser()))
                .isInstanceOf(AccessDeniedException.class);
        SubmissionRow row = service.accept(s.getId(), new AcceptRequest(null), hr);

        assertThat(row.status()).isEqualTo(RowStatus.ACCEPTED);
        assertThat(row.acceptedBy()).isEqualTo("Hana Officer");
        assertThatThrownBy(() -> service.accept(s.getId(), new AcceptRequest(null), hr)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.query(s.getId(), new QueryRequest("x"), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- ghost workers and salary holds ----

    @Test
    void unverifiedStaffAreListedAndCanOnlyBeHeldAfterTheCloseDate() {
        VerificationExercise e = openExercise(null, Set.of());
        submit(e, ada, Map.of());
        VerificationSubmission bolas = submit(e, bola, Map.of());
        service.query(bolas.getId(), new QueryRequest("Wrong account"), hr);

        assertThat(service.unverified(e.getId())).extracting(SubmissionRow::staffNumber).containsExactlyInAnyOrder("UNI/002", "UNI/003");
        assertThatThrownBy(() -> service.holdSalary(e.getId(), new HoldRequest(List.of(12L), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("after the close date");

        e.setClosesOn(TODAY.minusDays(1));
        assertThatThrownBy(() -> service.holdSalary(e.getId(), new HoldRequest(List.of(10L), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not verified");

        HoldResult first = service.holdSalary(e.getId(), new HoldRequest(List.of(11L, 12L), "Headcount audit"), hr);
        HoldResult again = service.holdSalary(e.getId(), new HoldRequest(List.of(12L), null), hr);

        assertThat(first).isEqualTo(new HoldResult(2, 0));
        assertThat(again).isEqualTo(new HoldResult(0, 1));
        assertThat(service.listHolds()).extracting(ActiveHold::staffNumber).containsExactly("UNI/002", "UNI/003");
        assertThat(service.unverified(e.getId())).allMatch(SubmissionRow::salaryHeld);
        verify(notifications).notify(eq(chidi.getUser()), contains("salary is on hold"), eq("/verification"));
    }

    @Test
    void payrollLeavesHeldStaffOutWithAReasonAndPaysThemOnceVerified() {
        PayrollRunRepository runs = mock(PayrollRunRepository.class);
        PayslipRepository payslips = mock(PayslipRepository.class);
        SalaryScaleRepository scales = mock(SalaryScaleRepository.class);
        PayComponentRepository components = mock(PayComponentRepository.class);
        PayrollService payroll = new PayrollService(scales, components, runs, payslips, staffProfiles, List.of(),
                mock(org.springframework.context.ApplicationEventPublisher.class));
        payroll.setHolds(List.of(new SalaryHoldPayrollCheck(service)));
        when(runs.findByPeriod(anyString())).thenReturn(Optional.empty());
        when(runs.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payslips.save(any(Payslip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
        when(scales.findByGradeLevelAndGradeStep(8, 3)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(8).gradeStep(3).annualBasic(new BigDecimal("1200000")).build()));
        when(staffProfiles.findAll()).thenReturn(List.of(ada, bola, chidi));

        VerificationExercise e = openExercise(null, Set.of());
        submit(e, ada, Map.of());
        e.setClosesOn(TODAY.minusDays(1));
        service.holdSalary(e.getId(), new HoldRequest(List.of(12L), null), hr);

        PayrollRunResponse held = payroll.generate(new GenerateRunRequest("2026-12"), hr);
        assertThat(held.staffCount()).isEqualTo(2);
        assertThat(held.heldCount()).isEqualTo(1);
        assertThat(held.held()).singleElement().asString()
                .startsWith("Chidi Eze (UNI/003): Salary held pending verification")
                .contains("Headcount 2026");

        // Chidi verifies late; accepting it lifts the hold and the next run pays them.
        VerificationSubmission late = submit(e, chidi, Map.of());
        service.accept(late.getId(), new AcceptRequest("Seen in person"), hr);
        assertThat(savedHolds.get(0).getLiftedAt()).isNotNull();
        assertThat(savedHolds.get(0).getLiftNote()).contains("Seen in person");
        verify(notifications).notify(eq(chidi.getUser()), contains("hold on your salary is lifted"), eq("/verification"));

        PayrollRunResponse paid = payroll.generate(new GenerateRunRequest("2027-01"), hr);
        assertThat(paid.heldCount()).isZero();
        assertThat(paid.held()).isEmpty();
        assertThat(paid.staffCount()).isEqualTo(3);
    }

    @Test
    void hrCanLiftAHoldByHandWithANote() {
        VerificationExercise e = openExercise(null, Set.of());
        e.setClosesOn(TODAY.minusDays(1));
        service.holdSalary(e.getId(), new HoldRequest(List.of(11L), null), hr);
        Long holdId = savedHolds.get(0).getId();

        assertThatThrownBy(() -> service.liftHold(holdId, new LiftRequest(""), hr)).isInstanceOf(IllegalArgumentException.class);
        service.liftHold(holdId, new LiftRequest("On approved study leave abroad"), hr);

        assertThat(service.holdReason(bola)).isEmpty();
        assertThatThrownBy(() -> service.liftHold(holdId, new LiftRequest("again"), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- notices, export, lifecycle ----

    @Test
    void openingNotifiesTheAudienceAndTheReminderGoesOutThreeDaysBeforeClosingToThoseStillToVerify() {
        VerificationExercise e = VerificationExercise.builder().title("Headcount 2026").opensOn(TODAY).closesOn(TODAY.plusDays(3)).build();
        e.setId(1L);
        when(exercises.findById(1L)).thenReturn(Optional.of(e));
        service.open(1L, hr);

        verify(notifications, times(3)).notify(any(), contains("is open"), eq("/verification"));
        assertThat(e.getOpenNoticeSentAt()).isNotNull();

        when(exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN)).thenReturn(List.of(e));
        submit(e, ada, Map.of());
        int sent = service.sendNotices();

        assertThat(sent).isEqualTo(2);
        verify(notifications, never()).notify(eq(ada.getUser()), contains("Reminder"), any());
        verify(notifications).notify(eq(bola.getUser()), contains("Reminder"), eq("/verification"));
        assertThat(service.sendNotices()).isZero();
    }

    @Test
    void aFutureExerciseIsAnnouncedWhenItsStartDateComes() {
        VerificationExercise e = VerificationExercise.builder().title("Headcount 2027").opensOn(TODAY.plusDays(2)).closesOn(TODAY.plusDays(30)).build();
        e.setId(2L);
        when(exercises.findById(2L)).thenReturn(Optional.of(e));
        when(exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN)).thenReturn(List.of(e));

        service.open(2L, hr);
        assertThat(service.sendNotices()).isZero();
        assertThat(service.mine(ada.getUser())).isEmpty();
        verifyNoInteractions(notifications);
    }

    @Test
    void csvExportListsEveryoneWithTheirStatusAndGuardsAgainstFormulas() {
        VerificationExercise e = openExercise(null, Set.of());
        VerificationSubmission s = submit(e, ada, Map.of());
        s.setStaffNote("=HYPERLINK(\"x\")");

        String csv = new String(service.resultsCsv(e.getId()), StandardCharsets.UTF_8);

        assertThat(csv).contains("\"Verification exercise\",\"Headcount 2026\"");
        assertThat(csv).contains("\"Ada Obi\",\"UNI/001\",\"Department of Physics\",\"Awaiting review\"");
        assertThat(csv).contains("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(csv).contains("\"Chidi Eze\",\"UNI/003\",\"Faculty of Science\",\"Not yet\"");
    }

    @Test
    void draftRulesAreEnforced() {
        when(orgUnits.findAllById(List.of(1L))).thenReturn(List.of(faculty));
        ManagedExercise draft = service.create(new ExerciseRequest("Headcount", null, null, List.of(1L), TODAY, TODAY.plusDays(14),
                List.of(DocumentType.IDENTIFICATION), false), hr);
        assertThat(draft.status()).isEqualTo(ExerciseStatus.DRAFT);
        assertThat(draft.audienceLabel()).isEqualTo("All serving staff in Faculty of Science");
        assertThat(draft.counts().audience()).isEqualTo(2);
        verifyNoInteractions(notifications);

        assertThatThrownBy(() -> service.create(new ExerciseRequest("Bad", null, null, null, TODAY, TODAY.minusDays(1), null, false), hr))
                .isInstanceOf(IllegalArgumentException.class);
        VerificationExercise open = openExercise(null, Set.of());
        assertThatThrownBy(() -> service.deleteDraft(open.getId())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.update(open.getId(), new ExerciseRequest("x", null, null, null, TODAY, TODAY, null, false), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- helpers ----

    private VerificationExercise openExercise(StaffCategory category, Set<OrgUnit> units) {
        VerificationExercise e = VerificationExercise.builder().title("Headcount 2026").audienceCategory(category)
                .units(new HashSet<>(units)).opensOn(TODAY.minusDays(5)).closesOn(TODAY.plusDays(10))
                .status(ExerciseStatus.OPEN).build();
        e.setId(nextId++);
        when(exercises.findById(e.getId())).thenReturn(Optional.of(e));
        List<VerificationExercise> all = new ArrayList<>(exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN));
        all.add(e);
        when(exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN)).thenReturn(all);
        return e;
    }

    private VerificationSubmission submit(VerificationExercise e, StaffProfile p, Map<ChangeType, Map<String, String>> corrections) {
        service.submit(e.getId(), new SubmitRequest(corrections, true, null), p.getUser());
        return savedSubmissions.stream().filter(s -> s.getExercise() == e && s.getStaffProfile() == p).findFirst().orElseThrow();
    }

    private static ChangeRequestResponse changeResponse(Long id, CreateChangeRequest r) {
        return new ChangeRequestResponse(id, 10L, "Ada Obi", "UNI/001", "ada", r.changeType(), r.changeType().label(),
                r.values(), null, null, r.reason(), ChangeStatus.PENDING, null, null, null, Instant.now());
    }

    private static Map<String, String> currentValues(StaffProfile p, ChangeType t) {
        Map<String, String> m = new LinkedHashMap<>();
        switch (t) {
            case LEGAL_NAME -> { m.put("firstName", p.getUser().getFirstName()); m.put("lastName", p.getUser().getLastName()); }
            case STAFF_NUMBER -> m.put("staffNumber", p.getStaffNumber());
            case GRADE_STEP -> { m.put("gradeLevel", String.valueOf(p.getGradeLevel())); m.put("gradeStep", String.valueOf(p.getGradeStep())); }
            case ORG_UNIT -> m.put("orgUnitCode", p.getOrgUnit() == null ? null : p.getOrgUnit().getCode());
            case BANK_DETAILS -> { m.put("bankName", p.getBankName()); m.put("bankAccountName", p.getBankAccountName()); m.put("bankAccountNumber", p.getBankAccountNumber()); }
            case DATE_OF_BIRTH -> m.put("dateOfBirth", String.valueOf(p.getDateOfBirth()));
            case FIRST_APPOINTMENT -> m.put("dateOfFirstAppointment", String.valueOf(p.getDateOfFirstAppointment()));
            default -> { }
        }
        return m;
    }

    private static OrgUnit unit(Long id, String name, String code, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code(code).parent(parent).build();
        u.setId(id);
        return u;
    }

    private static StaffProfile staff(Long id, String first, String last, String number, OrgUnit unit, StaffCategory category) {
        StaffProfile p = StaffProfile.builder().user(user(id + 100, first.toLowerCase(), first, last)).staffNumber(number)
                .orgUnit(unit).category(category).gradeLevel(8).gradeStep(3).bankName("First Bank")
                .bankAccountName(first + " " + last).bankAccountNumber("1234567890")
                .dateOfBirth(LocalDate.of(1985, 1, 1)).dateOfFirstAppointment(LocalDate.of(2012, 9, 1)).build();
        p.setId(id);
        return p;
    }

    private static User user(Long id, String username, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName(first);
        u.setLastName(last);
        u.setEnabled(true);
        return u;
    }
}
