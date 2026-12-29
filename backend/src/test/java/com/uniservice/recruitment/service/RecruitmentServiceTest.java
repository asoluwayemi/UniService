package com.uniservice.recruitment.service;

import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.RoleRepository;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.onboarding.service.OnboardingService;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.recruitment.dto.*;
import com.uniservice.recruitment.entity.*;
import com.uniservice.recruitment.repository.JobApplicationRepository;
import com.uniservice.recruitment.repository.JobVacancyRepository;
import com.uniservice.staff.dto.CreateStaffProfileRequest;
import com.uniservice.staff.dto.StaffProfileResponse;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.staff.service.StaffProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecruitmentServiceTest {

    @Mock private JobVacancyRepository vacancies;
    @Mock private JobApplicationRepository applications;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private UserRepository users;
    @Mock private RoleRepository roles;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private StaffProfileService staffProfileService;
    @Mock private OnboardingService onboarding;
    @Mock private NotificationService notifications;
    @Mock private com.uniservice.establishment.service.EstablishmentService establishment;

    private RecruitmentService service;
    private User hr;
    private JobVacancy vacancy;

    @BeforeEach
    void setUp() {
        service = new RecruitmentService(vacancies, applications, orgUnits, users, roles, passwordEncoder,
                staffProfiles, staffProfileService, onboarding, notifications, establishment);
        hr = new User();
        hr.setId(1L);
        hr.setUsername("hr@uni.edu");
        vacancy = JobVacancy.builder().title("Lecturer II").category(StaffCategory.ACADEMIC)
                .employmentType(EmploymentType.FULL_TIME).positions(1).status(VacancyStatus.OPEN).build();
        vacancy.setId(10L);
        lenient().when(applications.save(any(JobApplication.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(vacancies.save(any(JobVacancy.class))).thenAnswer(i -> i.getArgument(0));
    }

    private JobApplication application(ApplicationStatus status) {
        JobApplication a = JobApplication.builder().vacancy(vacancy).firstName("Ada").lastName("Obi")
                .email("Ada@Example.com").phone("0800").status(status).build();
        a.setId(5L);
        lenient().when(applications.findById(5L)).thenReturn(Optional.of(a));
        return a;
    }

    @Test
    void applyRejectsClosedVacancy() {
        vacancy.setStatus(VacancyStatus.CLOSED);
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));

        assertThatThrownBy(() -> service.applyForVacancy(10L, new ApplyRequest("Ada", "Obi", "a@b.com", null, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not open");
    }

    @Test
    void applyRejectsPastClosingDate() {
        vacancy.setClosingDate(LocalDate.now().minusDays(1));
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));

        assertThatThrownBy(() -> service.applyForVacancy(10L, new ApplyRequest("Ada", "Obi", "a@b.com", null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(applications, never()).save(any());
    }

    @Test
    void applyRejectsDuplicateEmail() {
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));
        when(applications.existsByVacancyAndEmailIgnoreCase(vacancy, "a@b.com")).thenReturn(true);

        assertThatThrownBy(() -> service.applyForVacancy(10L, new ApplyRequest("Ada", "Obi", "a@b.com", null, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already exists");
    }

    @Test
    void applySavesAndNotifiesHr() {
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        service.applyForVacancy(10L, new ApplyRequest("Ada", "Obi", "a@b.com", null, null, null));

        verify(applications).save(any(JobApplication.class));
        verify(notifications).notify(eq(hr), contains("Ada Obi"), eq("/recruitment"));
    }

    @Test
    void shortlistOnlyFromApplied() {
        application(ApplicationStatus.OFFERED);
        assertThatThrownBy(() -> service.shortlist(5L, hr)).isInstanceOf(IllegalArgumentException.class);

        JobApplication a = application(ApplicationStatus.APPLIED);
        assertThat(service.shortlist(5L, hr).status()).isEqualTo(ApplicationStatus.SHORTLISTED);
        assertThat(a.getUpdatedBy()).isEqualTo("hr@uni.edu");
    }

    @Test
    void offerRequiresInterview() {
        application(ApplicationStatus.SHORTLISTED);
        assertThatThrownBy(() -> service.makeOffer(5L, new OfferRequest("Grade 12"), hr))
                .isInstanceOf(IllegalArgumentException.class);

        JobApplication a = application(ApplicationStatus.INTERVIEW_SCHEDULED);
        ApplicationResponse r = service.makeOffer(5L, new OfferRequest("Grade 12"), hr);
        assertThat(r.status()).isEqualTo(ApplicationStatus.OFFERED);
        assertThat(a.getOfferedAt()).isNotNull();
    }

    @Test
    void declinedOfferRejects() {
        application(ApplicationStatus.OFFERED);
        assertThat(service.recordOfferResponse(5L, new OfferResponseRequest(false), hr).status())
                .isEqualTo(ApplicationStatus.REJECTED);
    }

    @Test
    void cannotRejectTerminalApplication() {
        application(ApplicationStatus.HIRED);
        assertThatThrownBy(() -> service.reject(5L, new RejectRequest("x"), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void interviewRescheduleAllowed() {
        application(ApplicationStatus.INTERVIEW_SCHEDULED);
        ApplicationResponse r = service.scheduleInterview(5L, new InterviewRequest(Instant.now(), "moved"), hr);
        assertThat(r.status()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
    }

    @Test
    void hireRequiresAcceptedOffer() {
        application(ApplicationStatus.OFFERED);
        assertThatThrownBy(() -> service.hire(5L, new HireRequest("S-1", LocalDate.now(), null), hr))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(staffProfileService);
    }

    @Test
    void hireRejectsExistingEmail() {
        application(ApplicationStatus.OFFER_ACCEPTED);
        when(users.existsByEmail("ada@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.hire(5L, new HireRequest("S-1", LocalDate.now(), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already exists");
    }

    @Test
    void hireCreatesUserProfileChecklistAndFillsVacancy() {
        JobApplication a = application(ApplicationStatus.OFFER_ACCEPTED);
        Role role = new Role();
        role.setName("ACADEMIC_STAFF");
        when(roles.findByName("ACADEMIC_STAFF")).thenReturn(Optional.of(role));
        when(passwordEncoder.encode(any())).thenReturn("hash");
        when(users.save(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            u.setId(99L);
            return u;
        });
        StaffProfileResponse created = mock(StaffProfileResponse.class);
        when(created.id()).thenReturn(7L);
        when(staffProfileService.create(any(CreateStaffProfileRequest.class))).thenReturn(created);
        StaffProfile profile = StaffProfile.builder().staffNumber("S-1").build();
        profile.setId(7L);
        when(staffProfiles.findById(7L)).thenReturn(Optional.of(profile));
        when(applications.countByVacancyAndStatus(vacancy, ApplicationStatus.HIRED)).thenReturn(1L);

        LocalDate start = LocalDate.of(2027, 1, 4);
        com.uniservice.establishment.entity.EstablishmentPost post = new com.uniservice.establishment.entity.EstablishmentPost();
        post.setDesignation("Lecturer I");
        vacancy.setEstablishmentPost(post);
        HireResponse response = service.hire(5L, new HireRequest("S-1", start, null), hr);

        assertThat(response.username()).isEqualTo("ada@example.com");
        assertThat(response.temporaryPassword()).hasSize(12);
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.HIRED);
        assertThat(a.getStaffProfile()).isSameAs(profile);
        assertThat(vacancy.getStatus()).isEqualTo(VacancyStatus.FILLED);

        ArgumentCaptor<CreateStaffProfileRequest> req = ArgumentCaptor.forClass(CreateStaffProfileRequest.class);
        verify(staffProfileService).create(req.capture());
        assertThat(req.getValue().getUserId()).isEqualTo(99L);
        assertThat(req.getValue().getDesignation()).isEqualTo("Lecturer I");
        verify(establishment).requireVacantPost(post);
        assertThat(req.getValue().getCategory()).isEqualTo(StaffCategory.ACADEMIC);
        verify(onboarding).startFromHire(profile, start, hr);
    }

    @Test
    void publishOnlyFromDraftOrClosed() {
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));
        assertThatThrownBy(() -> service.publish(10L, hr)).isInstanceOf(IllegalArgumentException.class);

        vacancy.setStatus(VacancyStatus.DRAFT);
        assertThat(service.publish(10L, hr).status()).isEqualTo(VacancyStatus.OPEN);
        verify(establishment).requireRoom(vacancy);
    }

    @Test
    void publishStopsWhenTheEstablishmentIsFull() {
        vacancy.setStatus(VacancyStatus.DRAFT);
        when(vacancies.findById(10L)).thenReturn(Optional.of(vacancy));
        doThrow(new IllegalArgumentException("Only 0 of 2 approved posts are free")).when(establishment).requireRoom(vacancy);

        assertThatThrownBy(() -> service.publish(10L, hr)).hasMessageContaining("Only 0 of 2");
        assertThat(vacancy.getStatus()).isEqualTo(VacancyStatus.DRAFT);
    }

    @Test
    void hireIntoAFullPostIsRefused() {
        com.uniservice.establishment.entity.EstablishmentPost post = new com.uniservice.establishment.entity.EstablishmentPost();
        post.setDesignation("Lecturer I");
        vacancy.setEstablishmentPost(post);
        application(ApplicationStatus.OFFER_ACCEPTED);
        doThrow(new IllegalArgumentException("are filled")).when(establishment).requireVacantPost(post);

        assertThatThrownBy(() -> service.hire(5L, new HireRequest("S-1", LocalDate.now(), null), hr)).hasMessageContaining("are filled");
        verifyNoInteractions(staffProfileService);
    }
}
