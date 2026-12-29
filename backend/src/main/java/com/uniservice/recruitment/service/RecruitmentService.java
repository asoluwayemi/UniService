package com.uniservice.recruitment.service;

import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.RoleRepository;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.establishment.entity.EstablishmentPost;
import com.uniservice.establishment.service.EstablishmentService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.onboarding.service.OnboardingService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.recruitment.dto.*;
import com.uniservice.recruitment.entity.*;
import com.uniservice.recruitment.repository.JobApplicationRepository;
import com.uniservice.recruitment.repository.JobVacancyRepository;
import com.uniservice.staff.dto.CreateStaffProfileRequest;
import com.uniservice.staff.dto.StaffProfileResponse;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.staff.service.StaffProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RecruitmentService {

    private static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JobVacancyRepository vacancies;
    private final JobApplicationRepository applications;
    private final OrgUnitRepository orgUnits;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final StaffProfileRepository staffProfiles;
    private final StaffProfileService staffProfileService;
    private final OnboardingService onboarding;
    private final NotificationService notifications;
    private final EstablishmentService establishment;

    // ---- vacancies (HR) ----

    @Transactional(readOnly = true)
    public List<VacancyResponse> listVacancies() {
        return vacancies.findAllByOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public VacancyResponse getVacancy(Long id) {
        return toResponse(findVacancy(id));
    }

    @Transactional
    public VacancyResponse createVacancy(VacancyRequest request, User actor) {
        JobVacancy vacancy = new JobVacancy();
        apply(vacancy, request);
        vacancy.setCreatedBy(actor.getUsername());
        vacancy.setUpdatedBy(actor.getUsername());
        return toResponse(vacancies.save(vacancy));
    }

    @Transactional
    public VacancyResponse updateVacancy(Long id, VacancyRequest request, User actor) {
        JobVacancy vacancy = findVacancy(id);
        if (vacancy.getStatus() == VacancyStatus.FILLED) {
            throw new IllegalArgumentException("A filled vacancy can no longer be edited");
        }
        apply(vacancy, request);
        if (vacancy.getStatus() == VacancyStatus.OPEN) establishment.requireRoom(vacancy);
        vacancy.setUpdatedBy(actor.getUsername());
        vacancy.setUpdatedAt(Instant.now());
        return toResponse(vacancies.save(vacancy));
    }

    @Transactional
    public VacancyResponse publish(Long id, User actor) {
        JobVacancy vacancy = findVacancy(id);
        if (vacancy.getStatus() != VacancyStatus.DRAFT && vacancy.getStatus() != VacancyStatus.CLOSED) {
            throw new IllegalArgumentException("Only draft or closed vacancies can be published");
        }
        establishment.requireRoom(vacancy);
        return setStatus(vacancy, VacancyStatus.OPEN, actor);
    }

    @Transactional
    public VacancyResponse close(Long id, User actor) {
        JobVacancy vacancy = findVacancy(id);
        if (vacancy.getStatus() != VacancyStatus.OPEN) {
            throw new IllegalArgumentException("Only open vacancies can be closed");
        }
        return setStatus(vacancy, VacancyStatus.CLOSED, actor);
    }

    // ---- public careers page ----

    @Transactional(readOnly = true)
    public List<PublicVacancyResponse> listOpenVacancies() {
        LocalDate today = LocalDate.now();
        return vacancies.findByStatusOrderByClosingDateAsc(VacancyStatus.OPEN).stream()
                .filter(v -> v.getClosingDate() == null || !v.getClosingDate().isBefore(today))
                .map(v -> new PublicVacancyResponse(v.getId(), v.getTitle(), v.getDescription(), v.getRequirements(),
                        v.getOrgUnit() == null ? null : v.getOrgUnit().getName(),
                        v.getCategory(), v.getEmploymentType(), v.getPositions(), v.getClosingDate()))
                .toList();
    }

    @Transactional
    public void applyForVacancy(Long vacancyId, ApplyRequest request) {
        JobVacancy vacancy = findVacancy(vacancyId);
        if (vacancy.getStatus() != VacancyStatus.OPEN
                || (vacancy.getClosingDate() != null && vacancy.getClosingDate().isBefore(LocalDate.now()))) {
            throw new IllegalArgumentException("This vacancy is not open for applications");
        }
        if (applications.existsByVacancyAndEmailIgnoreCase(vacancy, request.email())) {
            throw new IllegalArgumentException("An application with this email already exists for this vacancy");
        }
        JobApplication application = JobApplication.builder()
                .vacancy(vacancy)
                .firstName(request.firstName().trim())
                .lastName(request.lastName().trim())
                .email(request.email().trim())
                .phone(request.phone())
                .coverLetter(request.coverLetter())
                .cvUrl(request.cvUrl())
                .build();
        applications.save(application);

        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, "New application from " + application.getFirstName() + " "
                    + application.getLastName() + " for " + vacancy.getTitle(), "/recruitment");
        }
    }

    // ---- applications (HR) ----

    @Transactional(readOnly = true)
    public List<ApplicationResponse> listApplications(Long vacancyId) {
        return applications.findByVacancyOrderByCreatedAtDesc(findVacancy(vacancyId)).stream()
                .map(this::toResponse).toList();
    }

    @Transactional
    public ApplicationResponse shortlist(Long id, User actor) {
        JobApplication a = requireStatus(id, Set.of(ApplicationStatus.APPLIED), "shortlisted");
        a.setStatus(ApplicationStatus.SHORTLISTED);
        return save(a, actor);
    }

    @Transactional
    public ApplicationResponse scheduleInterview(Long id, InterviewRequest request, User actor) {
        JobApplication a = requireStatus(id,
                Set.of(ApplicationStatus.SHORTLISTED, ApplicationStatus.INTERVIEW_SCHEDULED), "scheduled for interview");
        a.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
        a.setInterviewAt(request.interviewAt());
        a.setInterviewNotes(request.notes());
        return save(a, actor);
    }

    @Transactional
    public ApplicationResponse recordInterviewFeedback(Long id, InterviewFeedbackRequest request, User actor) {
        JobApplication a = requireStatus(id, Set.of(ApplicationStatus.INTERVIEW_SCHEDULED), "given interview feedback");
        a.setRating(request.rating());
        a.setInterviewNotes(request.notes());
        return save(a, actor);
    }

    @Transactional
    public ApplicationResponse makeOffer(Long id, OfferRequest request, User actor) {
        JobApplication a = requireStatus(id, Set.of(ApplicationStatus.INTERVIEW_SCHEDULED), "made an offer");
        a.setStatus(ApplicationStatus.OFFERED);
        a.setOfferDetails(request.offerDetails());
        a.setOfferedAt(Instant.now());
        return save(a, actor);
    }

    @Transactional
    public ApplicationResponse recordOfferResponse(Long id, OfferResponseRequest request, User actor) {
        JobApplication a = requireStatus(id, Set.of(ApplicationStatus.OFFERED), "given an offer response");
        if (request.accepted()) {
            a.setStatus(ApplicationStatus.OFFER_ACCEPTED);
        } else {
            a.setStatus(ApplicationStatus.REJECTED);
            a.setRejectionReason("Offer declined by candidate");
        }
        return save(a, actor);
    }

    @Transactional
    public ApplicationResponse reject(Long id, RejectRequest request, User actor) {
        JobApplication a = find(id);
        if (a.getStatus().isTerminal()) {
            throw new IllegalArgumentException("This application is already " + a.getStatus());
        }
        a.setStatus(ApplicationStatus.REJECTED);
        a.setRejectionReason(request.reason());
        return save(a, actor);
    }

    /**
     * Turns an accepted candidate into a user account and staff profile, and starts their
     * onboarding checklist from the best matching template. Fills the vacancy once all its positions are hired.
     */
    @Transactional
    public HireResponse hire(Long id, HireRequest request, User actor) {
        JobApplication a = requireStatus(id, Set.of(ApplicationStatus.OFFER_ACCEPTED), "hired");
        JobVacancy vacancy = a.getVacancy();
        EstablishmentPost post = vacancy.getEstablishmentPost();
        establishment.requireVacantPost(post);
        String email = a.getEmail().toLowerCase();
        if (users.existsByEmail(email) || users.existsByUsername(email)) {
            throw new IllegalArgumentException("A user with email '" + email + "' already exists");
        }
        String roleName = vacancy.getCategory() == StaffCategory.ACADEMIC ? "ACADEMIC_STAFF" : "NON_ACADEMIC_STAFF";
        Role role = roles.findByName(roleName)
                .orElseThrow(() -> new IllegalArgumentException("Role " + roleName + " is not configured"));

        String temporaryPassword = generatePassword();
        User user = users.save(User.builder()
                .username(email)
                .email(email)
                .firstName(a.getFirstName())
                .lastName(a.getLastName())
                .passwordHash(passwordEncoder.encode(temporaryPassword))
                .enabled(true)
                .roles(new java.util.HashSet<>(Set.of(role)))
                .build());

        CreateStaffProfileRequest profileRequest = new CreateStaffProfileRequest();
        profileRequest.setUserId(user.getId());
        profileRequest.setStaffNumber(request.staffNumber());
        profileRequest.setPhone(a.getPhone());
        profileRequest.setCategory(vacancy.getCategory());
        profileRequest.setDesignation(request.designation() != null && !request.designation().isBlank()
                ? request.designation() : post != null ? post.getDesignation() : vacancy.getTitle());
        profileRequest.setOrgUnitId(vacancy.getOrgUnit() == null ? null : vacancy.getOrgUnit().getId());
        profileRequest.setEmploymentType(vacancy.getEmploymentType());
        profileRequest.setDateOfHire(request.dateOfHire());
        profileRequest.setDateOfFirstAppointment(request.dateOfHire());
        profileRequest.setDateAppointedToPresentPost(request.dateOfHire());
        StaffProfileResponse created = staffProfileService.create(profileRequest);
        StaffProfile profile = staffProfiles.findById(created.id()).orElseThrow();

        a.setStatus(ApplicationStatus.HIRED);
        a.setStaffProfile(profile);
        save(a, actor);
        onboarding.startFromHire(profile, request.dateOfHire(), actor);

        if (applications.countByVacancyAndStatus(vacancy, ApplicationStatus.HIRED) >= vacancy.getPositions()) {
            vacancy.setStatus(VacancyStatus.FILLED);
            vacancies.save(vacancy);
        }
        return new HireResponse(a.getId(), profile.getId(), user.getUsername(), temporaryPassword);
    }

    // ---- helpers ----

    private VacancyResponse setStatus(JobVacancy vacancy, VacancyStatus status, User actor) {
        vacancy.setStatus(status);
        vacancy.setUpdatedBy(actor.getUsername());
        vacancy.setUpdatedAt(Instant.now());
        return toResponse(vacancies.save(vacancy));
    }

    private void apply(JobVacancy vacancy, VacancyRequest request) {
        OrgUnit orgUnit = null;
        if (request.orgUnitId() != null) {
            orgUnit = orgUnits.findById(request.orgUnitId())
                    .orElseThrow(() -> new IllegalArgumentException("Organization unit not found"));
        }
        vacancy.setTitle(request.title().trim());
        vacancy.setDescription(request.description());
        vacancy.setRequirements(request.requirements());
        EstablishmentPost post = null;
        if (request.establishmentPostId() != null) {
            post = establishment.post(request.establishmentPostId());
            establishment.checkMatches(post, orgUnit, request.category());
            if (orgUnit == null) orgUnit = post.getOrgUnit();
        }
        vacancy.setOrgUnit(orgUnit);
        vacancy.setEstablishmentPost(post);
        vacancy.setCategory(request.category());
        vacancy.setEmploymentType(request.employmentType());
        vacancy.setPositions(request.positions());
        vacancy.setClosingDate(request.closingDate());
    }

    private JobVacancy findVacancy(Long id) {
        return vacancies.findById(id).orElseThrow(() -> new IllegalArgumentException("Vacancy not found"));
    }

    private JobApplication find(Long id) {
        return applications.findById(id).orElseThrow(() -> new IllegalArgumentException("Application not found"));
    }

    private JobApplication requireStatus(Long id, Set<ApplicationStatus> allowed, String action) {
        JobApplication a = find(id);
        if (!allowed.contains(a.getStatus())) {
            throw new IllegalArgumentException("An application that is " + a.getStatus() + " cannot be " + action);
        }
        return a;
    }

    private ApplicationResponse save(JobApplication a, User actor) {
        a.setUpdatedBy(actor.getUsername());
        a.setUpdatedAt(Instant.now());
        return toResponse(applications.save(a));
    }

    private static String generatePassword() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(PASSWORD_ALPHABET.charAt(RANDOM.nextInt(PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    private VacancyResponse toResponse(JobVacancy v) {
        return new VacancyResponse(v.getId(), v.getTitle(), v.getDescription(), v.getRequirements(),
                v.getOrgUnit() == null ? null : v.getOrgUnit().getId(),
                v.getOrgUnit() == null ? null : v.getOrgUnit().getName(),
                v.getCategory(), v.getEmploymentType(), v.getPositions(), v.getClosingDate(), v.getStatus(),
                applications.countByVacancy(v), applications.countByVacancyAndStatus(v, ApplicationStatus.HIRED),
                v.getEstablishmentPost() == null ? null : v.getEstablishmentPost().getId(),
                v.getEstablishmentPost() == null ? null : v.getEstablishmentPost().getDesignation() + ", " + v.getEstablishmentPost().getOrgUnit().getName());
    }

    private ApplicationResponse toResponse(JobApplication a) {
        return new ApplicationResponse(a.getId(), a.getVacancy().getId(), a.getVacancy().getTitle(),
                a.getFirstName(), a.getLastName(), a.getEmail(), a.getPhone(), a.getCoverLetter(), a.getCvUrl(),
                a.getStatus(), a.getCreatedAt(), a.getInterviewAt(), a.getInterviewNotes(), a.getRating(),
                a.getOfferDetails(), a.getOfferedAt(), a.getRejectionReason(),
                a.getStaffProfile() == null ? null : a.getStaffProfile().getId());
    }
}
