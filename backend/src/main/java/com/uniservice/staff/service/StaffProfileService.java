package com.uniservice.staff.service;

import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.dto.UserSummaryResponse;
import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.org.service.OrgUnitService;
import com.uniservice.org.service.RoleSyncService;
import com.uniservice.staff.dto.*;
import com.uniservice.staff.entity.AcademicQualification;
import com.uniservice.staff.entity.EmploymentHistory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.AcademicQualificationRepository;
import com.uniservice.staff.repository.EmploymentHistoryRepository;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StaffProfileService {

    private final StaffProfileRepository staffProfileRepository;
    private final AcademicQualificationRepository qualificationRepository;
    private final EmploymentHistoryRepository employmentHistoryRepository;
    private final UserRepository userRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AppraisalService appraisalService;
    private final OrgUnitService orgUnitService;
    private final RoleSyncService roleSyncService;

    public List<StaffProfileSummaryResponse> listAll(User caller) {
        if (hasAuthority(caller, "STAFF_READ")) {
            return staffProfileRepository.findAll().stream().map(StaffProfileSummaryResponse::from).toList();
        }
        Set<Long> allowedOrgUnitIds = orgUnitService.descendantOrgUnitIdsForHeadedUnits(caller);
        return staffProfileRepository.findAll().stream()
                .filter(p -> isOwnProfile(p, caller)
                        || (p.getOrgUnit() != null && allowedOrgUnitIds.contains(p.getOrgUnit().getId())))
                .map(StaffProfileSummaryResponse::from)
                .toList();
    }

    public StaffProfileResponse getById(Long id, User caller) {
        StaffProfile profile = findProfile(id);
        assertCanView(profile, caller);
        return toResponse(profile);
    }

    public StaffProfile getOrCreateProfileFor(User currentUser) {
        return staffProfileRepository.findByUser(currentUser)
                .orElseGet(() -> {
                    String staffNum = "STAFF-" + String.format("%04d", currentUser.getId());
                    StaffProfile newProfile = StaffProfile.builder()
                            .user(currentUser)
                            .staffNumber(staffNum)
                            .category(com.uniservice.staff.entity.StaffCategory.ACADEMIC)
                            .employmentType(com.uniservice.staff.entity.EmploymentType.FULL_TIME)
                            .employmentStatus(com.uniservice.staff.entity.EmploymentStatus.ACTIVE)
                            .dateOfHire(java.time.LocalDate.now())
                            .gradeLevel(10)
                            .gradeStep(1)
                            .designation("Staff Member")
                            .build();
                    return staffProfileRepository.save(newProfile);
                });
    }

    public StaffProfileResponse getMine(User currentUser) {
        StaffProfile profile = getOrCreateProfileFor(currentUser);
        return toResponse(profile);
    }

    @Transactional
    public StaffProfileResponse updateMyContactInfo(User currentUser, UpdateContactInfoRequest request) {
        StaffProfile profile = getOrCreateProfileFor(currentUser);
        // Date of birth, gender and nationality can be filled in once; changing them afterwards needs HR approval
        // (a profile change request), because they drive retirement dates, pensions and statutory records.
        profile.setDateOfBirth(setOnce("date of birth", profile.getDateOfBirth(), request.getDateOfBirth()));
        profile.setGender(setOnce("gender", profile.getGender(), request.getGender()));
        profile.setNationality(setOnce("nationality", blankToNull(profile.getNationality()), blankToNull(request.getNationality())));
        profile.setPhone(request.getPhone());
        profile.setAddress(request.getAddress());
        profile.setEmergencyContactName(request.getEmergencyContactName());
        profile.setEmergencyContactRelationship(request.getEmergencyContactRelationship());
        profile.setEmergencyContactPhone(request.getEmergencyContactPhone());
        StaffProfile saved = staffProfileRepository.save(profile);
        return toResponse(saved);
    }

    /** Keeps the current value when none is sent, accepts a first value, refuses a different one. */
    private static <T> T setOnce(String label, T current, T requested) {
        if (requested == null || current == null || current.equals(requested)) {
            return requested == null ? current : requested;
        }
        throw new IllegalArgumentException("To change your " + label + ", send HR a change request from your profile page.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Transactional
    public StaffProfileResponse addMyQualification(User currentUser, AddQualificationRequest request) {
        StaffProfile profile = getOrCreateProfileFor(currentUser);
        return addQualification(profile, request);
    }

    @Transactional
    public StaffProfileResponse removeMyQualification(User currentUser, Long qualificationId) {
        StaffProfile profile = getOrCreateProfileFor(currentUser);
        return removeQualification(profile, qualificationId);
    }

    public List<StaffColleagueResponse> listColleagues(User caller) {
        return staffProfileRepository.findAll().stream()
                .filter(p -> p.getUser() != null && !p.getUser().getId().equals(caller.getId()))
                .map(StaffColleagueResponse::from)
                .toList();
    }

    public List<UserSummaryResponse> listEligibleUsers() {
        return userRepository.findAll().stream()
                .filter(u -> !staffProfileRepository.existsByUser(u))
                .map(u -> new UserSummaryResponse(
                        u.getId(), u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(),
                        u.isEnabled(),
                        u.getRoles().stream().map(Role::getName).collect(Collectors.toCollection(TreeSet::new))))
                .toList();
    }

    @Transactional
    public StaffProfileResponse create(CreateStaffProfileRequest request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (staffProfileRepository.existsByUser(user)) {
            throw new IllegalArgumentException("This user already has a staff profile");
        }
        assertStaffNumberAvailable(request.getStaffNumber(), null);

        StaffProfile profile = StaffProfile.builder()
                .user(user)
                .staffNumber(request.getStaffNumber())
                .dateOfBirth(request.getDateOfBirth())
                .gender(request.getGender())
                .phone(request.getPhone())
                .address(request.getAddress())
                .nationality(request.getNationality())
                .category(request.getCategory())
                .designation(request.getDesignation())
                .orgUnit(resolveOrgUnit(request.getOrgUnitId()))
                .employmentType(request.getEmploymentType())
                .dateOfHire(request.getDateOfHire())
                .contractStartDate(request.getContractStartDate())
                .contractEndDate(request.getContractEndDate())
                .bankName(request.getBankName())
                .bankAccountName(request.getBankAccountName())
                .bankAccountNumber(request.getBankAccountNumber())
                .dateOfFirstAppointment(request.getDateOfFirstAppointment())
                .dateAppointedToPresentPost(request.getDateAppointedToPresentPost())
                .scheduleOfDuties(request.getScheduleOfDuties())
                .presentScaleAndSalary(request.getPresentScaleAndSalary())
                .dateOfNextIncrement(request.getDateOfNextIncrement())
                .lastPromotionDate(request.getLastPromotionDate())
                .promotionDueDate(request.getPromotionDueDate())
                .gradeLevel(request.getGradeLevel())
                .gradeStep(request.getGradeStep())
                .cadre(request.getCadre())
                .ippisNumber(request.getIppisNumber())
                .nin(request.getNin())
                .tin(request.getTin())
                .build();

        StaffProfile saved = staffProfileRepository.save(profile);
        roleSyncService.syncHrStaffRole(saved);
        return toResponse(saved);
    }

    @Transactional
    public StaffProfileResponse update(Long id, UpdateStaffProfileRequest request) {
        StaffProfile profile = findProfile(id);

        profile.setDateOfBirth(request.getDateOfBirth());
        profile.setGender(request.getGender());
        profile.setPhone(request.getPhone());
        profile.setAddress(request.getAddress());
        profile.setNationality(request.getNationality());
        profile.setCategory(request.getCategory());
        profile.setDesignation(request.getDesignation());
        profile.setOrgUnit(resolveOrgUnit(request.getOrgUnitId()));
        profile.setEmploymentType(request.getEmploymentType());
        profile.setEmploymentStatus(request.getEmploymentStatus());
        profile.setDateOfHire(request.getDateOfHire());
        profile.setContractStartDate(request.getContractStartDate());
        profile.setContractEndDate(request.getContractEndDate());
        profile.setBankName(request.getBankName());
        profile.setBankAccountName(request.getBankAccountName());
        profile.setBankAccountNumber(request.getBankAccountNumber());
        profile.setDateOfFirstAppointment(request.getDateOfFirstAppointment());
        profile.setDateAppointedToPresentPost(request.getDateAppointedToPresentPost());
        profile.setScheduleOfDuties(request.getScheduleOfDuties());
        profile.setPresentScaleAndSalary(request.getPresentScaleAndSalary());
        profile.setDateOfNextIncrement(request.getDateOfNextIncrement());
        profile.setLastPromotionDate(request.getLastPromotionDate());
        profile.setPromotionDueDate(request.getPromotionDueDate());
        profile.setGradeLevel(request.getGradeLevel());
        profile.setGradeStep(request.getGradeStep());
        profile.setCadre(request.getCadre());
        profile.setIppisNumber(request.getIppisNumber());
        profile.setNin(request.getNin());
        profile.setTin(request.getTin());

        StaffProfile saved = staffProfileRepository.save(profile);
        roleSyncService.syncHrStaffRole(saved);
        return toResponse(saved);
    }

    @Transactional
    public StaffProfileResponse addQualification(Long staffProfileId, AddQualificationRequest request) {
        return addQualification(findProfile(staffProfileId), request);
    }

    @Transactional
    public StaffProfileResponse removeQualification(Long staffProfileId, Long qualificationId) {
        return removeQualification(findProfile(staffProfileId), qualificationId);
    }

    private StaffProfileResponse addQualification(StaffProfile profile, AddQualificationRequest request) {
        AcademicQualification qualification = AcademicQualification.builder()
                .staffProfile(profile)
                .degree(request.getDegree())
                .fieldOfStudy(request.getFieldOfStudy())
                .institution(request.getInstitution())
                .yearObtained(request.getYearObtained())
                .documentUrl(request.getDocumentUrl())
                .build();
        qualificationRepository.save(qualification);
        return toResponse(profile);
    }

    private StaffProfileResponse removeQualification(StaffProfile profile, Long qualificationId) {
        AcademicQualification qualification = qualificationRepository.findById(qualificationId)
                .orElseThrow(() -> new NoSuchElementException("Qualification not found"));
        if (!qualification.getStaffProfile().getId().equals(profile.getId())) {
            throw new IllegalArgumentException("This qualification does not belong to the given staff profile");
        }
        qualificationRepository.delete(qualification);
        return toResponse(profile);
    }

    @Transactional
    public StaffProfileResponse addEmploymentHistory(Long staffProfileId, AddEmploymentHistoryRequest request) {
        StaffProfile profile = findProfile(staffProfileId);
        EmploymentHistory history = EmploymentHistory.builder()
                .staffProfile(profile)
                .organization(request.getOrganization())
                .positionTitle(request.getPositionTitle())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .description(request.getDescription())
                .build();
        employmentHistoryRepository.save(history);
        return toResponse(profile);
    }

    @Transactional
    public StaffProfileResponse removeEmploymentHistory(Long staffProfileId, Long historyId) {
        StaffProfile profile = findProfile(staffProfileId);
        EmploymentHistory history = employmentHistoryRepository.findById(historyId)
                .orElseThrow(() -> new NoSuchElementException("Employment history entry not found"));
        if (!history.getStaffProfile().getId().equals(profile.getId())) {
            throw new IllegalArgumentException("This employment history entry does not belong to the given staff profile");
        }
        employmentHistoryRepository.delete(history);
        return toResponse(profile);
    }

    private StaffProfile findProfile(Long id) {
        return staffProfileRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
    }

    private boolean isOwnProfile(StaffProfile profile, User caller) {
        return profile.getUser() != null && profile.getUser().getId().equals(caller.getId());
    }

    private boolean hasAuthority(User user, String permissionName) {
        return user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .anyMatch(p -> p.getName().equals(permissionName));
    }

    private void assertCanView(StaffProfile profile, User caller) {
        if (isOwnProfile(profile, caller) || hasAuthority(caller, "STAFF_READ")) {
            return;
        }
        Set<Long> allowedOrgUnitIds = orgUnitService.descendantOrgUnitIdsForHeadedUnits(caller);
        boolean inSubtree = profile.getOrgUnit() != null && allowedOrgUnitIds.contains(profile.getOrgUnit().getId());
        if (!inSubtree) {
            throw new AccessDeniedException("You do not have access to this staff profile");
        }
    }

    private void assertStaffNumberAvailable(String staffNumber, Long excludingProfileId) {
        staffProfileRepository.findByStaffNumber(staffNumber)
                .filter(existing -> !existing.getId().equals(excludingProfileId))
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("Staff number '" + staffNumber + "' is already in use");
                });
    }

    private OrgUnit resolveOrgUnit(Long orgUnitId) {
        if (orgUnitId == null) {
            return null;
        }
        OrgUnit orgUnit = orgUnitRepository.findById(orgUnitId)
                .orElseThrow(() -> new IllegalArgumentException("Org unit not found"));
        if (orgUnit.getStatus() != OrgUnitStatus.ACTIVE) {
            throw new IllegalArgumentException("Org unit is archived");
        }
        return orgUnit;
    }

    private StaffProfileResponse toResponse(StaffProfile profile) {
        List<AcademicQualification> qualifications = qualificationRepository.findByStaffProfile(profile);
        List<EmploymentHistory> employmentHistory = employmentHistoryRepository.findByStaffProfile(profile);
        int completedAppraisalsSincePromotion = appraisalService.countCompletedAppraisalsSincePromotion(profile);

        java.time.LocalDate baseline = profile.getLastPromotionDate() != null ? profile.getLastPromotionDate()
                : profile.getDateAppointedToPresentPost() != null ? profile.getDateAppointedToPresentPost()
                : profile.getDateOfHire();
        boolean tenureFulfilled = baseline != null && !java.time.LocalDate.now().isBefore(baseline.plusYears(3));
        boolean eligibleForPromotion = completedAppraisalsSincePromotion >= 3 && tenureFulfilled;

        return StaffProfileResponse.from(profile, qualifications, employmentHistory,
                completedAppraisalsSincePromotion, eligibleForPromotion);
    }
}
