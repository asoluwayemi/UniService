package com.uniservice.profilechange.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.profilechange.dto.ProfileChangeDtos.ChangeRequestResponse;
import com.uniservice.profilechange.dto.ProfileChangeDtos.CreateChangeRequest;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.profilechange.repository.ProfileChangeRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.Gender;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Staff ask for changes to sensitive record details; HR reviews them. Approval applies the change and keeps the old
 * values. Nobody can approve a change to their own record or a request they made, so one person alone can never
 * redirect a salary or rewrite a date of birth.
 */
@Service
@RequiredArgsConstructor
public class ProfileChangeService {

    private static final TypeReference<LinkedHashMap<String, String>> MAP = new TypeReference<>() {};

    private final ProfileChangeRequestRepository requests;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final ObjectMapper json;
    private final Clock clock;
    private final OrgUnitRepository orgUnits;

    /** Whether the staff member already has a request of this kind waiting for HR (only one may be open at a time). */
    @Transactional(readOnly = true)
    public boolean hasPending(StaffProfile profile, ChangeType type) {
        return requests.existsByStaffProfileAndChangeTypeAndStatus(profile, type, ChangeStatus.PENDING);
    }

    // ---- staff ----

    @Transactional
    public ChangeRequestResponse create(User user, CreateChangeRequest request) {
        StaffProfile profile = myProfile(user);
        ChangeType type = request.changeType();
        Map<String, String> values = validate(type, request.values());
        if (values.equals(currentValues(profile, type))) {
            throw new IllegalArgumentException("These are already the details on your record; there is nothing to change.");
        }
        if (requests.existsByStaffProfileAndChangeTypeAndStatus(profile, type, ChangeStatus.PENDING)) {
            throw new IllegalArgumentException("You already have a " + type.label().toLowerCase()
                    + " change waiting for HR. Withdraw it first if you need to correct it.");
        }
        ProfileChangeRequest saved = requests.save(ProfileChangeRequest.builder()
                .staffProfile(profile).requestedBy(user).changeType(type)
                .requestedValues(write(values)).reason(request.reason().trim()).build());
        String who = displayName(profile);
        users.findByRoles_NameAndEnabledTrue("HR_ADMIN").stream()
                .filter(hr -> !hr.getId().equals(user.getId()))
                .forEach(hr -> notifications.notify(hr, who + " asked to change their " + type.label().toLowerCase()
                        + ". Please review it.", "/profile-changes"));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ChangeRequestResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> requests.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional
    public ChangeRequestResponse withdraw(Long id, User user) {
        ProfileChangeRequest request = find(id);
        if (!request.getStaffProfile().getId().equals(myProfile(user).getId())) {
            throw new AccessDeniedException("This request is not yours");
        }
        requirePending(request);
        request.setStatus(ChangeStatus.WITHDRAWN);
        return toResponse(requests.save(request));
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<ChangeRequestResponse> list(boolean pendingOnly) {
        List<ProfileChangeRequest> rows = pendingOnly
                ? requests.findByStatusOrderByCreatedAtAsc(ChangeStatus.PENDING)
                : requests.findTop200ByOrderByCreatedAtDesc();
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<ChangeRequestResponse> forStaff(Long staffProfileId) {
        StaffProfile profile = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
        return requests.findByStaffProfileOrderByCreatedAtDesc(profile).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ChangeRequestResponse approve(Long id, User reviewer, String comment) {
        ProfileChangeRequest request = find(id);
        requirePending(request);
        requireIndependentReviewer(request, reviewer);
        StaffProfile profile = request.getStaffProfile();
        ChangeType type = request.getChangeType();
        // Validate again: the rules or the record may have changed since the request was made.
        Map<String, String> values = validate(type, read(request.getRequestedValues()));

        request.setPreviousValues(write(currentValues(profile, type)));
        apply(profile, type, values);
        request.setStatus(ChangeStatus.APPROVED);
        request.setReviewedBy(reviewer.getUsername());
        request.setReviewedAt(clock.instant());
        request.setReviewComment(blankToNull(comment));
        ProfileChangeRequest saved = requests.save(request);

        String message = type == ChangeType.BANK_DETAILS
                ? "Your bank details were updated. Salary will be paid to the new account from the next payroll. "
                  + "If you did not ask for this, contact HR now."
                : "Your request to change your " + type.label().toLowerCase() + " was approved and your record is updated.";
        notifyOwner(profile, message);
        return toResponse(saved);
    }

    @Transactional
    public ChangeRequestResponse reject(Long id, User reviewer, String comment) {
        ProfileChangeRequest request = find(id);
        requirePending(request);
        requireIndependentReviewer(request, reviewer);
        if (comment == null || comment.isBlank()) {
            throw new IllegalArgumentException("Say why the request is rejected, so the staff member can put it right.");
        }
        request.setStatus(ChangeStatus.REJECTED);
        request.setReviewedBy(reviewer.getUsername());
        request.setReviewedAt(clock.instant());
        request.setReviewComment(comment.trim());
        ProfileChangeRequest saved = requests.save(request);
        notifyOwner(request.getStaffProfile(), "Your request to change your " + request.getChangeType().label().toLowerCase()
                + " was not approved: " + comment.trim());
        return toResponse(saved);
    }

    // ---- rules ----

    /** Checks the fields for the kind of change and returns them trimmed and normalised, in a fixed order. */
    Map<String, String> validate(ChangeType type, Map<String, String> raw) {
        if (raw == null || !type.fields().containsAll(raw.keySet())) {
            throw new IllegalArgumentException("A " + type.label().toLowerCase() + " change takes these details: "
                    + String.join(", ", type.fields()) + ".");
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String field : type.fields()) {
            String value = raw.get(field) == null ? "" : raw.get(field).trim();
            if (value.isEmpty()) {
                throw new IllegalArgumentException("Fill in " + field + ".");
            }
            out.put(field, normalise(field, value));
        }
        return out;
    }

    private String normalise(String field, String value) {
        switch (field) {
            case "bankName", "bankAccountName" -> maxLength(field, value, 150);
            case "bankAccountNumber" -> {
                String digits = value.replaceAll("[\\s-]", "");
                if (!digits.matches("\\d{6,20}")) {
                    throw new IllegalArgumentException("The account number should be 6 to 20 digits.");
                }
                return digits;
            }
            case "firstName", "lastName", "nationality" -> maxLength(field, value, 100);
            case "dateOfBirth" -> {
                LocalDate date;
                try {
                    date = LocalDate.parse(value);
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("Give the date of birth as YYYY-MM-DD.");
                }
                int age = Period.between(date, LocalDate.now(clock)).getYears();
                if (age < 15 || age > 100) {
                    throw new IllegalArgumentException("That date of birth does not look right; check the year.");
                }
                return date.toString();
            }
            case "gender" -> {
                try {
                    return Gender.valueOf(value.toUpperCase()).name();
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Gender should be MALE, FEMALE or OTHER.");
                }
            }
            case "nin" -> {
                String digits = value.replaceAll("\\s", "");
                if (!digits.matches("\\d{11}")) {
                    throw new IllegalArgumentException("The NIN should be 11 digits.");
                }
                return digits;
            }
            case "tin" -> {
                if (!value.matches("[A-Za-z0-9-]{4,50}")) {
                    throw new IllegalArgumentException("The TIN should be 4 to 50 letters, digits or dashes.");
                }
                return value.toUpperCase();
            }
            case "staffNumber" -> {
                if (!value.matches("[A-Za-z0-9./-]{2,30}")) {
                    throw new IllegalArgumentException("The staff number should be 2 to 30 letters, digits, dots, slashes or dashes.");
                }
                return value.toUpperCase();
            }
            case "gradeLevel", "gradeStep" -> {
                int n;
                try {
                    n = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException((field.equals("gradeLevel") ? "The grade level" : "The step") + " should be a whole number.");
                }
                if (n < 1 || n > 20) {
                    throw new IllegalArgumentException((field.equals("gradeLevel") ? "The grade level" : "The step") + " should be between 1 and 20.");
                }
                return String.valueOf(n);
            }
            case "orgUnitCode" -> {
                OrgUnit unit = orgUnits.findByCodeIgnoreCaseAndStatus(value, OrgUnitStatus.ACTIVE)
                        .orElseThrow(() -> new IllegalArgumentException("There is no active unit with the code " + value + "."));
                return unit.getCode();
            }
            case "dateOfFirstAppointment" -> {
                LocalDate date;
                try {
                    date = LocalDate.parse(value);
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("Give the date of first appointment as YYYY-MM-DD.");
                }
                if (date.isAfter(LocalDate.now(clock)) || date.getYear() < 1940) {
                    throw new IllegalArgumentException("That date of first appointment does not look right.");
                }
                return date.toString();
            }
            default -> throw new IllegalArgumentException("Unknown detail: " + field);
        }
        return value;
    }

    private static void maxLength(String field, String value, int max) {
        if (value.length() > max) {
            throw new IllegalArgumentException(field + " is too long (at most " + max + " characters).");
        }
    }

    public Map<String, String> currentValues(StaffProfile p, ChangeType type) {
        Map<String, String> m = new LinkedHashMap<>();
        User u = p.getUser();
        switch (type) {
            case BANK_DETAILS -> {
                m.put("bankName", p.getBankName());
                m.put("bankAccountName", p.getBankAccountName());
                m.put("bankAccountNumber", p.getBankAccountNumber());
            }
            case LEGAL_NAME -> {
                m.put("firstName", u == null ? null : u.getFirstName());
                m.put("lastName", u == null ? null : u.getLastName());
            }
            case DATE_OF_BIRTH -> m.put("dateOfBirth", p.getDateOfBirth() == null ? null : p.getDateOfBirth().toString());
            case GENDER -> m.put("gender", p.getGender() == null ? null : p.getGender().name());
            case NATIONALITY -> m.put("nationality", p.getNationality());
            case NIN -> m.put("nin", p.getNin());
            case TIN -> m.put("tin", p.getTin());
            case STAFF_NUMBER -> m.put("staffNumber", p.getStaffNumber());
            case GRADE_STEP -> {
                m.put("gradeLevel", p.getGradeLevel() == null ? null : p.getGradeLevel().toString());
                m.put("gradeStep", p.getGradeStep() == null ? null : p.getGradeStep().toString());
            }
            case ORG_UNIT -> m.put("orgUnitCode", p.getOrgUnit() == null ? null : p.getOrgUnit().getCode());
            case FIRST_APPOINTMENT -> m.put("dateOfFirstAppointment",
                    p.getDateOfFirstAppointment() == null ? null : p.getDateOfFirstAppointment().toString());
        }
        return m;
    }

    private void apply(StaffProfile p, ChangeType type, Map<String, String> v) {
        switch (type) {
            case BANK_DETAILS -> {
                p.setBankName(v.get("bankName"));
                p.setBankAccountName(v.get("bankAccountName"));
                p.setBankAccountNumber(v.get("bankAccountNumber"));
            }
            case LEGAL_NAME -> {
                User u = p.getUser();
                u.setFirstName(v.get("firstName"));
                u.setLastName(v.get("lastName"));
                users.save(u);
            }
            case DATE_OF_BIRTH -> p.setDateOfBirth(LocalDate.parse(v.get("dateOfBirth")));
            case GENDER -> p.setGender(Gender.valueOf(v.get("gender")));
            case NATIONALITY -> p.setNationality(v.get("nationality"));
            case NIN -> p.setNin(v.get("nin"));
            case TIN -> p.setTin(v.get("tin"));
            case STAFF_NUMBER -> {
                staffProfiles.findByStaffNumber(v.get("staffNumber"))
                        .filter(other -> !Objects.equals(other.getId(), p.getId()))
                        .ifPresent(other -> {
                            throw new IllegalArgumentException("Staff number " + v.get("staffNumber") + " already belongs to someone else.");
                        });
                p.setStaffNumber(v.get("staffNumber"));
            }
            case GRADE_STEP -> {
                p.setGradeLevel(Integer.valueOf(v.get("gradeLevel")));
                p.setGradeStep(Integer.valueOf(v.get("gradeStep")));
            }
            case ORG_UNIT -> p.setOrgUnit(orgUnits.findByCodeIgnoreCaseAndStatus(v.get("orgUnitCode"), OrgUnitStatus.ACTIVE)
                    .orElseThrow(() -> new IllegalArgumentException("That unit is no longer active.")));
            case FIRST_APPOINTMENT -> p.setDateOfFirstAppointment(LocalDate.parse(v.get("dateOfFirstAppointment")));
        }
        staffProfiles.save(p);
    }

    private static void requireIndependentReviewer(ProfileChangeRequest request, User reviewer) {
        User owner = request.getStaffProfile().getUser();
        if (Objects.equals(request.getRequestedBy().getId(), reviewer.getId())
                || (owner != null && Objects.equals(owner.getId(), reviewer.getId()))) {
            throw new AccessDeniedException("Someone else in HR must review a change to your own record.");
        }
    }

    private static void requirePending(ProfileChangeRequest request) {
        if (request.getStatus() != ChangeStatus.PENDING) {
            throw new IllegalArgumentException("This request was already " + request.getStatus().name().toLowerCase() + ".");
        }
    }

    // ---- helpers ----

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff record yet. Contact HR."));
    }

    private ProfileChangeRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Change request not found"));
    }

    private void notifyOwner(StaffProfile profile, String message) {
        if (profile.getUser() != null) {
            notifications.notify(profile.getUser(), message, "/staff/me");
        }
    }

    private static String displayName(StaffProfile p) {
        User u = p.getUser();
        String name = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? p.getStaffNumber() : name;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String write(Map<String, String> values) {
        try {
            return json.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, String> read(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return json.readValue(text, MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private ChangeRequestResponse toResponse(ProfileChangeRequest r) {
        StaffProfile p = r.getStaffProfile();
        return new ChangeRequestResponse(r.getId(), p.getId(), displayName(p), p.getStaffNumber(),
                r.getRequestedBy().getUsername(), r.getChangeType(), r.getChangeType().label(),
                read(r.getRequestedValues()),
                r.getStatus() == ChangeStatus.PENDING ? currentValues(p, r.getChangeType()) : null,
                read(r.getPreviousValues()), r.getReason(), r.getStatus(), r.getReviewedBy(), r.getReviewedAt(),
                r.getReviewComment(), r.getCreatedAt());
    }
}
