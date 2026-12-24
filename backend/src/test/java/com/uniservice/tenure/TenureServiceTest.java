package com.uniservice.tenure;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.tenure.config.TenureProperties;
import com.uniservice.tenure.dto.TenureDtos.*;
import com.uniservice.tenure.entity.TenureEvent;
import com.uniservice.tenure.entity.TenureEventType;
import com.uniservice.tenure.repository.TenureEventRepository;
import com.uniservice.tenure.service.TenureService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TenureServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock private StaffProfileRepository staffProfiles;
    @Mock private TenureEventRepository events;
    @Mock private SeparationRequestRepository separations;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private TenureService service;
    private User hr;
    private final List<TenureEvent> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new TenureService(staffProfiles, events, separations, users, notifications, new TenureProperties(),
                new RetirementRule(new RetirementProperties()),
                Clock.fixed(Instant.parse("2026-06-01T08:00:00Z"), ZoneOffset.UTC));
        hr = user(100L, "hr.officer");
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        when(staffProfiles.save(any(StaffProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(events.save(any(TenureEvent.class))).thenAnswer(inv -> { saved.add(inv.getArgument(0)); return inv.getArgument(0); });
    }

    private static User user(Long id, String username) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName("First" + id);
        u.setLastName("Last");
        return u;
    }

    private StaffProfile staff(long id, LocalDate dob, LocalDate firstAppointment, String designation) {
        StaffProfile p = StaffProfile.builder().user(user(id, "staff" + id)).staffNumber("S-" + id)
                .dateOfBirth(dob).dateOfFirstAppointment(firstAppointment).dateOfHire(firstAppointment)
                .designation(designation).employmentType(EmploymentType.FULL_TIME).build();
        p.setId(id);
        when(staffProfiles.findById(id)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void retirement_isTheEarlierOfAge65And35YearsOfService() {
        // Joined at 25: 35 years of service (2027) comes before age 65 (2030).
        StaffProfile early = staff(1, LocalDate.of(1965, 3, 10), LocalDate.of(1992, 1, 15), "Senior Lecturer");
        assertThat(service.retirement(early)).isEqualTo(new TenureService.Retirement(LocalDate.of(2027, 1, 15), "35 years of service"));

        // Joined at 40: age 65 comes first.
        StaffProfile late = staff(2, LocalDate.of(1962, 8, 1), LocalDate.of(2002, 5, 1), "Registrar");
        assertThat(service.retirement(late)).isEqualTo(new TenureService.Retirement(LocalDate.of(2027, 8, 1), "Age 65"));
    }

    @Test
    void professorialCadreRetiresAt70_butNotAssistantProfessors_andContractStaffHaveNoRetirementDate() {
        StaffProfile prof = staff(3, LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1), "Professor of Chemistry");
        assertThat(service.retirement(prof)).isEqualTo(new TenureService.Retirement(LocalDate.of(2030, 4, 4), "Age 70 (professorial cadre)"));

        StaffProfile associate = staff(4, LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1), "Assistant Professor");
        assertThat(service.retirement(associate).basis()).isEqualTo("Age 65");

        StaffProfile contract = staff(5, LocalDate.of(1955, 1, 1), LocalDate.of(2020, 1, 1), "Visiting Lecturer");
        contract.setEmploymentType(EmploymentType.CONTRACT);
        assertThat(service.retirement(contract)).isNull();
    }

    @Test
    void probation_isEstimatedForRecentHiresOnly_andEndsWhenConfirmed() {
        StaffProfile recent = staff(6, LocalDate.of(1990, 1, 1), LocalDate.of(2025, 2, 1), "Lecturer II");
        assertThat(service.probation(recent)).isEqualTo(new TenureService.Probation(LocalDate.of(2027, 2, 1), true));

        StaffProfile longServing = staff(7, LocalDate.of(1980, 1, 1), LocalDate.of(2010, 2, 1), "Lecturer I");
        assertThat(service.probation(longServing)).isNull();

        recent.setConfirmedOn(LocalDate.of(2026, 5, 1));
        assertThat(service.probation(recent)).isNull();
    }

    @Test
    void overview_listsWhatFallsDueWithinTheHorizon_soonestFirst_andFlagsOpenExitCases() {
        StaffProfile retiring = staff(8, LocalDate.of(1961, 9, 1), LocalDate.of(1995, 1, 1), "Chief Technologist"); // 65 on 2026-09-01
        StaffProfile overdueProbation = staff(9, LocalDate.of(1992, 1, 1), LocalDate.of(2024, 1, 1), "Lecturer II");
        overdueProbation.setProbationEndDate(LocalDate.of(2026, 1, 1));
        StaffProfile contract = staff(10, LocalDate.of(1970, 1, 1), LocalDate.of(2024, 1, 1), "Visiting Professor");
        contract.setEmploymentType(EmploymentType.CONTRACT);
        contract.setContractEndDate(LocalDate.of(2026, 7, 31));
        StaffProfile farOff = staff(11, LocalDate.of(1985, 1, 1), LocalDate.of(2012, 1, 1), "Lecturer I");
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED))
                .thenReturn(List.of(farOff, contract, overdueProbation, retiring));
        when(separations.existsByStaffProfileAndStatusIn(eq(retiring), anyCollection())).thenReturn(true);

        TenureOverview o = service.overview(12);

        assertThat(o.retirements()).singleElement().satisfies(r -> {
            assertThat(r.staffProfileId()).isEqualTo(8L);
            assertThat(r.dueDate()).isEqualTo(LocalDate.of(2026, 9, 1));
            assertThat(r.exitCaseOpen()).isTrue();
        });
        assertThat(o.probation()).singleElement().satisfies(r -> {
            assertThat(r.overdue()).isTrue();
            assertThat(r.daysLeft()).isNegative();
        });
        assertThat(o.contracts()).extracting(TenureRow::staffProfileId).containsExactly(10L);

        TenureCounts counts = service.counts();
        assertThat(counts.probationDue()).isEqualTo(1);
        assertThat(counts.contractsEnding()).isEqualTo(1);
        assertThat(counts.retirementsWithoutExit()).as("exit case already open").isZero();
    }

    @Test
    void confirm_recordsTheDecision_andTellsTheStaffMember() {
        StaffProfile p = staff(12, LocalDate.of(1990, 1, 1), LocalDate.of(2024, 5, 1), "Lecturer II");
        p.setProbationEndDate(LocalDate.of(2026, 5, 1));

        TenureSummary s = service.confirm(12L, new ConfirmRequest(LocalDate.of(2026, 5, 1), "Good reports"), hr);

        assertThat(s.confirmedOn()).isEqualTo(LocalDate.of(2026, 5, 1));
        assertThat(saved).singleElement().satisfies(e -> {
            assertThat(e.getEventType()).isEqualTo(TenureEventType.CONFIRMED);
            assertThat(e.getRecordedBy()).isEqualTo("hr.officer");
        });
        verify(notifications).notify(eq(p.getUser()), contains("confirmed with effect from 2026-05-01"), eq("/staff/me"));

        assertThatThrownBy(() -> service.confirm(12L, new ConfirmRequest(TODAY, null), hr)).hasMessageContaining("already confirmed");
    }

    @Test
    void decisions_rejectFutureOrEarlyDates_ownRecords_andExtensionsWithoutAReason() {
        StaffProfile p = staff(13, LocalDate.of(1990, 1, 1), LocalDate.of(2024, 9, 1), "Lecturer II");
        p.setProbationEndDate(LocalDate.of(2026, 9, 1));

        assertThatThrownBy(() -> service.confirm(13L, new ConfirmRequest(TODAY.plusDays(1), null), hr)).hasMessageContaining("future");
        assertThatThrownBy(() -> service.confirm(13L, new ConfirmRequest(LocalDate.of(2024, 1, 1), null), hr)).hasMessageContaining("hire date");
        assertThatThrownBy(() -> service.extendProbation(13L, new NewDateRequest(LocalDate.of(2026, 8, 1), "x"), hr)).hasMessageContaining("after the current");
        assertThatThrownBy(() -> service.extendProbation(13L, new NewDateRequest(LocalDate.of(2027, 3, 1), " "), hr)).hasMessageContaining("reason");
        assertThatThrownBy(() -> service.confirm(13L, new ConfirmRequest(TODAY, null), p.getUser())).isInstanceOf(AccessDeniedException.class);

        p.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThatThrownBy(() -> service.confirm(13L, new ConfirmRequest(TODAY, null), hr)).hasMessageContaining("left");
        assertThat(saved).isEmpty();
    }

    @Test
    void extendProbation_andRenewContract_keepTheOldDate() {
        StaffProfile p = staff(14, LocalDate.of(1990, 1, 1), LocalDate.of(2024, 9, 1), "Lecturer II");
        service.extendProbation(14L, new NewDateRequest(LocalDate.of(2027, 3, 1), "Needs a second teaching assessment"), hr);
        assertThat(p.getProbationEndDate()).isEqualTo(LocalDate.of(2027, 3, 1));
        assertThat(saved.get(0).getPreviousDate()).as("estimated end").isEqualTo(LocalDate.of(2026, 9, 1));

        StaffProfile c = staff(15, LocalDate.of(1970, 1, 1), LocalDate.of(2024, 1, 1), "Visiting Lecturer");
        c.setEmploymentType(EmploymentType.CONTRACT);
        c.setContractEndDate(LocalDate.of(2026, 7, 31));
        assertThatThrownBy(() -> service.renewContract(15L, new NewDateRequest(LocalDate.of(2026, 7, 1), null), hr)).hasMessageContaining("after 2026-07-31");
        service.renewContract(15L, new NewDateRequest(LocalDate.of(2027, 7, 31), null), hr);
        assertThat(c.getContractEndDate()).isEqualTo(LocalDate.of(2027, 7, 31));
        assertThat(saved.get(1).getPreviousDate()).isEqualTo(LocalDate.of(2026, 7, 31));

        StaffProfile permanent = staff(16, LocalDate.of(1980, 1, 1), LocalDate.of(2010, 1, 1), "Lecturer I");
        assertThatThrownBy(() -> service.renewContract(16L, new NewDateRequest(LocalDate.of(2027, 1, 1), null), hr)).hasMessageContaining("permanent");
    }

    @Test
    void sendNotices_tellsEachPersonOncePerDate_andSendsHrOneSummary_leavingRetirementsToTheRetirementModule() {
        StaffProfile retiring = staff(17, LocalDate.of(1961, 12, 1), LocalDate.of(1995, 1, 1), "Chief Technologist");
        StaffProfile contract = staff(18, LocalDate.of(1970, 1, 1), LocalDate.of(2024, 1, 1), "Visiting Lecturer");
        contract.setEmploymentType(EmploymentType.CONTRACT);
        contract.setContractEndDate(LocalDate.of(2026, 7, 15));
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(retiring, contract));

        assertThat(service.sendNotices()).isEqualTo(1);
        verify(notifications, never()).notify(eq(retiring.getUser()), any(), any());
        verify(notifications).notify(eq(contract.getUser()), contains("contract ends on 2026-07-15"), any());
        ArgumentCaptor<String> summary = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(eq(hr), summary.capture(), eq("/tenure"));
        assertThat(summary.getValue()).contains("1 contract ending").doesNotContain("retirement");

        when(events.existsByStaffProfileAndEventTypeAndNewDate(any(), any(), any())).thenReturn(true);
        clearInvocations(notifications);
        assertThat(service.sendNotices()).isZero();
        verifyNoInteractions(notifications);
    }
}
