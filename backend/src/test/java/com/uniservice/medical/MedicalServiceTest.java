package com.uniservice.medical;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.service.LeaveRequestService;
import com.uniservice.medical.dto.MedicalDtos.*;
import com.uniservice.medical.entity.*;
import com.uniservice.medical.repository.*;
import com.uniservice.medical.service.MedicalAccess;
import com.uniservice.medical.service.MedicalService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MedicalServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final String DIAGNOSIS = "Acute malaria";
    private static final String NOTES = "BP 150/95; refer to cardiology";

    @Mock private FitnessCheckRepository checks;
    @Mock private SickNoteRepository sickNotes;
    @Mock private HealthInsuranceEnrolmentRepository enrolments;
    @Mock private DependantChangeRequestRepository dependantRequests;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private LeaveRequestService leave;
    @Mock private AuditService audit;
    @Mock private NotificationService notifications;

    private MedicalService service;
    private User adaUser;
    private User hr;
    private User doctor;
    private User bayo;
    private StaffProfile ada;
    private StaffProfile bayoProfile;
    private FitnessCheck check;
    private SickNote note;

    @BeforeEach
    void setUp() {
        service = new MedicalService(checks, sickNotes, enrolments, dependantRequests, staffProfiles, users, leave, audit,
                notifications, Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "ada@uni.edu", "Ada", "Obi");
        hr = user(9L, "hr@uni.edu", "Hauwa", "Bello");
        doctor = user(11L, "dr@uni.edu", "Tunde", "Ajayi");
        bayo = user(12L, "bayo@uni.edu", "Bayo", "Ade");
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(10L);
        bayoProfile = StaffProfile.builder().user(bayo).staffNumber("UI/5678").employmentStatus(EmploymentStatus.ACTIVE).build();
        bayoProfile.setId(20L);
        check = FitnessCheck.builder().staffProfile(ada).checkType(FitnessCheckType.PERIODIC).checkDate(TODAY.minusMonths(3))
                .examiner("Dr Ajayi").outcome(FitnessOutcome.FIT_WITH_RESTRICTIONS).restrictions("No night shifts")
                .nextDueDate(TODAY.plusMonths(9)).clinicalNotes(NOTES).build();
        check.setId(1L);
        note = SickNote.builder().staffProfile(ada).startDate(TODAY.minusDays(5)).endDate(TODAY.minusDays(2)).numberOfDays(4)
                .issuingDoctor("Dr Ajayi").reason(DIAGNOSIS).build();
        note.setId(2L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByUser(bayo)).thenReturn(Optional.of(bayoProfile));
        lenient().when(checks.findByStaffProfileOrderByCheckDateDescIdDesc(ada)).thenReturn(List.of(check));
        lenient().when(sickNotes.findByStaffProfileOrderByStartDateDescIdDesc(ada)).thenReturn(List.of(note));
        lenient().when(enrolments.findByStaffProfile(any())).thenReturn(Optional.empty());
        lenient().when(dependantRequests.findByStaffProfileOrderByCreatedAtDesc(any())).thenReturn(List.of());
        lenient().when(checks.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(sickNotes.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(dependantRequests.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(enrolments.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---- confidentiality ----

    @Test
    void hrSeesOutcomesRestrictionsAndDates_butNeverNotesReasonsOrTheDoctor() {
        MedicalFile file = service.staffFile(10L, hr, MedicalAccess.HR, "10.0.0.1");

        assertThat(file.clinicalAccess()).isFalse();
        FitnessCheckResponse c = file.fitnessChecks().get(0);
        assertThat(c.outcome()).isEqualTo(FitnessOutcome.FIT_WITH_RESTRICTIONS);
        assertThat(c.restrictions()).isEqualTo("No night shifts");
        assertThat(c.clinicalNotes()).isNull();
        SickNoteResponse s = file.sickNotes().get(0);
        assertThat(s.startDate()).isEqualTo(TODAY.minusDays(5));
        assertThat(s.numberOfDays()).isEqualTo(4);
        assertThat(s.label()).isEqualTo("Sick leave");
        assertThat(s.reason()).isNull();
        assertThat(s.issuingDoctor()).isNull();
        assertThat(file.toString()).doesNotContain(DIAGNOSIS).doesNotContain(NOTES);
    }

    @Test
    void medicalStaffSeeEverything() {
        MedicalFile file = service.staffFile(10L, doctor, MedicalAccess.CLINICAL, "10.0.0.2");

        assertThat(file.clinicalAccess()).isTrue();
        assertThat(file.fitnessChecks().get(0).clinicalNotes()).isEqualTo(NOTES);
        assertThat(file.sickNotes().get(0).reason()).isEqualTo(DIAGNOSIS);
        assertThat(file.sickNotes().get(0).issuingDoctor()).isEqualTo("Dr Ajayi");
    }

    @Test
    void everyReadOfSomeoneElsesFile_isAudited() {
        service.staffFile(10L, hr, MedicalAccess.HR, "10.0.0.1");
        service.staffFile(10L, doctor, MedicalAccess.CLINICAL, "10.0.0.2");

        verify(audit).record(eq("hr@uni.edu"), eq("READ"), contains("/api/medical/staff/10"), eq(200), eq("10.0.0.1"));
        verify(audit).record(eq("dr@uni.edu"), eq("READ"), contains("/api/medical/staff/10"), eq(200), eq("10.0.0.2"));
    }

    @Test
    void theOwnerReadingTheirOwnRecord_isNotAudited_andSeesItInFull() {
        MedicalFile mine = service.mine(adaUser);

        assertThat(mine.staffProfileId()).isEqualTo(10L);
        assertThat(mine.sickNotes().get(0).reason()).isEqualTo(DIAGNOSIS);
        verifyNoInteractions(audit);
    }

    @Test
    void staffOnlyEverGetTheirOwnRecord() {
        MedicalFile mine = service.mine(bayo);

        assertThat(mine.staffProfileId()).isEqualTo(20L);
        assertThat(mine.fitnessChecks()).isEmpty();
        assertThat(mine.sickNotes()).isEmpty();
        verify(checks, never()).findByStaffProfileOrderByCheckDateDescIdDesc(ada);
    }

    @Test
    void someoneWithoutMedicalOrHrAccess_isRefused_andNothingIsRead() {
        assertThatThrownBy(() -> service.staffFile(10L, bayo, MedicalAccess.NONE, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.dueChecks(MedicalAccess.NONE)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(checks, sickNotes, audit);
    }

    @Test
    void accessComesFromThePermissionOrTheHrRole() {
        assertThat(MedicalAccess.of(Set.of("MEDICAL_MANAGE", "ROLE_HR_ADMIN"))).isEqualTo(MedicalAccess.CLINICAL);
        assertThat(MedicalAccess.of(Set.of("ROLE_HR_ADMIN", "STAFF_WRITE"))).isEqualTo(MedicalAccess.HR);
        assertThat(MedicalAccess.of(Set.of("STAFF_WRITE", "ROLE_STAFF"))).isEqualTo(MedicalAccess.NONE);
    }

    // ---- sick notes and leave ----

    @Test
    void sickNoteRecordedAsLeave_sendsOnlyTheDatesToTheLeaveModule_andNotificationsCarryNoDiagnosis() {
        LeaveRequest leaveRequest = new LeaveRequest();
        when(leave.recordCertifiedSickLeave(ada, TODAY.minusDays(3), TODAY.plusDays(1), doctor)).thenReturn(leaveRequest);

        SickNoteResponse r = service.recordSickNote(new RecordSickNote(10L, TODAY.minusDays(3), TODAY.plusDays(1),
                "Dr Ajayi", DIAGNOSIS, true), doctor);

        assertThat(r.numberOfDays()).isEqualTo(5);
        assertThat(r.recordedAsLeave()).isTrue();
        verify(leave).recordCertifiedSickLeave(ada, TODAY.minusDays(3), TODAY.plusDays(1), doctor);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(eq(adaUser), message.capture(), eq("/my-health"));
        assertThat(message.getValue()).doesNotContain(DIAGNOSIS);
    }

    @Test
    void sickNoteWithoutLeave_canBeRecordedAsLeaveLater_butOnlyOnce() {
        when(sickNotes.findById(2L)).thenReturn(Optional.of(note));
        when(leave.recordCertifiedSickLeave(any(), any(), any(), any())).thenReturn(new LeaveRequest());

        assertThat(service.recordSickNoteAsLeave(2L, doctor).recordedAsLeave()).isTrue();
        assertThatThrownBy(() -> service.recordSickNoteAsLeave(2L, doctor)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sickNoteEndingBeforeItStarts_isRejected() {
        assertThatThrownBy(() -> service.recordSickNote(new RecordSickNote(10L, TODAY, TODAY.minusDays(1), "Dr", "x", false), doctor))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(leave);
    }

    // ---- fitness checks ----

    @Test
    void restrictionsMustBeDescribed_whenFitWithRestrictions() {
        assertThatThrownBy(() -> service.recordFitnessCheck(new RecordFitnessCheck(10L, FitnessCheckType.RETURN_TO_WORK, TODAY,
                "Dr Ajayi", FitnessOutcome.FIT_WITH_RESTRICTIONS, " ", null, null, null), doctor))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("restrictions");
    }

    @Test
    void reviewOutcome_needsAReviewDate_whichBecomesTheNextDueDate_andTheOldCheckIsSuperseded() {
        when(checks.findByStaffProfileAndSupersededFalse(ada)).thenReturn(List.of(check));

        FitnessCheckResponse r = service.recordFitnessCheck(new RecordFitnessCheck(10L, FitnessCheckType.PERIODIC, TODAY,
                "Dr Ajayi", FitnessOutcome.REVIEW, "ignored", TODAY.plusWeeks(6), null, NOTES), doctor);

        assertThat(r.nextDueDate()).isEqualTo(TODAY.plusWeeks(6));
        assertThat(r.restrictions()).isNull();
        assertThat(r.current()).isTrue();
        assertThat(check.isSuperseded()).isTrue();
        assertThatThrownBy(() -> service.recordFitnessCheck(new RecordFitnessCheck(10L, FitnessCheckType.PERIODIC, TODAY,
                "Dr Ajayi", FitnessOutcome.REVIEW, null, null, null, null), doctor)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dueChecks_flagOverdueOnes_andCarryNoClinicalDetail() {
        check.setNextDueDate(TODAY.minusDays(1));
        when(checks.findBySupersededFalseAndNextDueDateLessThanEqualOrderByNextDueDateAsc(TODAY.plusDays(30))).thenReturn(List.of(check));

        List<DueCheck> due = service.dueChecks(MedicalAccess.HR);

        assertThat(due).singleElement().satisfies(d -> {
            assertThat(d.overdue()).isTrue();
            assertThat(d.staffName()).isEqualTo("Ada Obi");
        });
        assertThat(due.toString()).doesNotContain(NOTES);
    }

    // ---- insurance and dependants ----

    @Test
    void staffAskToAddADependant_andApprovalAddsThemToTheEnrolment() {
        HealthInsuranceEnrolment enrolment = HealthInsuranceEnrolment.builder().staffProfile(ada).scheme(InsuranceScheme.NHIS)
                .membershipNumber("NHIS-1").startDate(TODAY.minusYears(1)).build();
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(enrolment));
        when(users.findByRoles_NameAndEnabledTrue(anyString())).thenReturn(List.of(hr));

        DependantChangeResponse asked = service.requestAddDependant(adaUser,
                new DependantInput("Chidi Obi", DependantRelationship.CHILD, LocalDate.of(2019, 4, 2)));
        assertThat(asked.status()).isEqualTo(DependantChangeStatus.PENDING);
        verify(notifications).notify(eq(hr), anyString(), eq("/medical"));

        ArgumentCaptor<DependantChangeRequest> saved = ArgumentCaptor.forClass(DependantChangeRequest.class);
        verify(dependantRequests).save(saved.capture());
        DependantChangeRequest request = saved.getValue();
        request.setId(40L);
        when(dependantRequests.findById(40L)).thenReturn(Optional.of(request));

        service.decideDependantRequest(40L, true, null, hr, MedicalAccess.HR);

        assertThat(enrolment.getDependants()).extracting(InsuranceDependant::getFullName).containsExactly("Chidi Obi");
        assertThat(request.getStatus()).isEqualTo(DependantChangeStatus.APPROVED);
    }

    @Test
    void askingToAddADependant_countsPendingRequestsAgainstTheSchemeLimit() {
        HealthScheme scheme = HealthScheme.builder().name("NHIS formal sector").schemeType(InsuranceScheme.NHIS)
                .premiumBasis(PremiumBasis.FIXED).premiumValue(java.math.BigDecimal.TEN).employeeSharePercent(java.math.BigDecimal.TEN)
                .maxSpouses(1).maxChildren(1).effectiveFrom(TODAY.minusYears(1)).build();
        HealthInsuranceEnrolment enrolment = HealthInsuranceEnrolment.builder().staffProfile(ada).scheme(InsuranceScheme.NHIS)
                .healthScheme(scheme).startDate(TODAY.minusYears(1)).build();
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(enrolment));
        when(dependantRequests.findByStaffProfileOrderByCreatedAtDesc(ada)).thenReturn(List.of(DependantChangeRequest.builder()
                .staffProfile(ada).changeType(DependantChangeType.ADD).fullName("First Obi").relationship(DependantRelationship.CHILD).build()));

        assertThatThrownBy(() -> service.requestAddDependant(adaUser,
                new DependantInput("Second Obi", DependantRelationship.CHILD, LocalDate.of(2020, 1, 1))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at most 1 child");
        verify(dependantRequests, never()).save(any());
    }

    @Test
    void staffCannotCancelSomeoneElsesRequest() {
        DependantChangeRequest r = DependantChangeRequest.builder().staffProfile(ada).changeType(DependantChangeType.ADD)
                .fullName("X").relationship(DependantRelationship.SPOUSE).build();
        when(dependantRequests.findById(7L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.cancelDependantRequest(bayo, 7L)).isInstanceOf(AccessDeniedException.class);
        assertThat(r.getStatus()).isEqualTo(DependantChangeStatus.PENDING);
    }

    @Test
    void decliningNeedsAReason() {
        DependantChangeRequest r = DependantChangeRequest.builder().staffProfile(ada).changeType(DependantChangeType.ADD)
                .fullName("X").relationship(DependantRelationship.SPOUSE).build();
        when(dependantRequests.findById(7L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.decideDependantRequest(7L, false, " ", hr, MedicalAccess.HR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anHmoEnrolmentNeedsTheHmoName() {
        assertThatThrownBy(() -> service.saveEnrolment(10L, new SaveEnrolment(InsuranceScheme.HMO, null, "HMO-1", "Gold",
                TODAY, null, List.of()), MedicalAccess.HR)).isInstanceOf(IllegalArgumentException.class);

        EnrolmentResponse saved = service.saveEnrolment(10L, new SaveEnrolment(InsuranceScheme.HMO, "Hygeia", "HMO-1", "Gold",
                TODAY, null, List.of(new DependantInput("Ngozi Obi", DependantRelationship.SPOUSE, null))), MedicalAccess.HR);
        assertThat(saved.hmoName()).isEqualTo("Hygeia");
        assertThat(saved.dependants()).hasSize(1);
    }

    private static User user(Long id, String username, String first, String last) {
        User u = User.builder().username(username).firstName(first).lastName(last).build();
        u.setId(id);
        return u;
    }
}
