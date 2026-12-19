package com.uniservice.letters.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.letters.dto.LetterDtos.*;
import com.uniservice.letters.entity.*;
import com.uniservice.letters.repository.IssuedLetterRepository;
import com.uniservice.letters.repository.LetterRequestRepository;
import com.uniservice.letters.repository.LetterTemplateRepository;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class LetterService {

    static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final LetterTemplateRepository templates;
    private final IssuedLetterRepository letters;
    private final LetterRequestRepository requests;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final BrandingService branding;
    private final NotificationService notifications;
    private final MailProperties mail;
    private final Clock clock;

    // ---- templates ----

    @Transactional(readOnly = true)
    public List<TemplateResponse> templates() {
        return templates.findAllByOrderByNameAsc().stream().map(LetterService::toResponse).toList();
    }

    public List<Placeholder> placeholders() { return LetterRenderer.PLACEHOLDERS; }

    @Transactional
    public TemplateResponse createTemplate(TemplateRequest req) {
        String code = req.code().trim().toUpperCase(Locale.ROOT);
        if (templates.existsByCodeIgnoreCase(code)) throw new IllegalArgumentException("A template with code " + code + " already exists");
        LetterTemplate t = new LetterTemplate();
        t.setCode(code);
        apply(t, req);
        return toResponse(templates.save(t));
    }

    @Transactional
    public TemplateResponse updateTemplate(Long id, TemplateRequest req) {
        LetterTemplate t = findTemplate(id);
        String code = req.code().trim().toUpperCase(Locale.ROOT);
        if (!code.equalsIgnoreCase(t.getCode()) && templates.existsByCodeIgnoreCase(code)) {
            throw new IllegalArgumentException("A template with code " + code + " already exists");
        }
        t.setCode(code);
        apply(t, req);
        return toResponse(t);
    }

    private void apply(LetterTemplate t, TemplateRequest req) {
        List<String> unknown = LetterRenderer.unknownPlaceholders(req.heading(), req.addressee(), req.body());
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("Unknown placeholder" + (unknown.size() > 1 ? "s" : "") + ": "
                    + String.join(", ", unknown.stream().map(k -> "{{" + k + "}}").toList()));
        }
        t.setName(req.name().trim());
        t.setHeading(req.heading().trim());
        t.setAddressee(blankToNull(req.addressee()));
        t.setBody(req.body().strip());
        t.setClosing(req.closing().trim());
        t.setSelfService(req.selfService());
        t.setActive(req.active());
    }

    // ---- issuing ----

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), LetterRenderer.fullName(s), s.getStaffNumber(),
                        s.getOrgUnit() == null ? null : s.getOrgUnit().getName()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public Preview preview(PreviewRequest req) {
        StaffProfile staff = findStaff(req.staffProfileId());
        LetterRequest request = req.requestId() == null ? null : findRequest(req.requestId());
        if (request != null && !request.getStaffProfile().getId().equals(staff.getId())) {
            throw new IllegalArgumentException("That request is from another member of staff");
        }
        Long templateId = req.templateId() != null ? req.templateId() : request == null ? null : request.getTemplate().getId();
        if (templateId == null) throw new IllegalArgumentException("Choose a letter template");
        LetterTemplate t = findTemplate(templateId);

        String purpose = firstNonBlank(req.purpose(), request == null ? null : request.getPurpose());
        Map<String, String> values = LetterRenderer.values(staff, branding.branding().name(), LocalDate.now(clock), purpose);
        String addresseeTemplate = firstNonBlank(req.addressee(), request == null ? null : request.getAddressee(), t.getAddressee());

        var heading = LetterRenderer.render(t.getHeading(), values);
        var addressee = LetterRenderer.render(addresseeTemplate, values);
        var body = LetterRenderer.render(t.getBody(), values);
        List<String> missing = LetterRenderer.merge(LetterRenderer.merge(heading.missing(), addressee.missing()), body.missing());
        return new Preview(heading.text(), addressee.text(), body.text(), t.getClosing(), missing);
    }

    @Transactional
    public LetterResponse issue(IssueRequest req, User by) {
        StaffProfile staff = findStaff(req.staffProfileId());
        for (String part : new String[]{req.heading(), req.addressee(), req.body()}) {
            if (LetterRenderer.hasPlaceholders(part)) {
                throw new IllegalArgumentException("Fill in or remove every {{placeholder}} before issuing the letter");
            }
        }
        LetterRequest request = null;
        if (req.requestId() != null) {
            request = findRequest(req.requestId());
            if (!request.getStaffProfile().getId().equals(staff.getId())) {
                throw new IllegalArgumentException("That request is from another member of staff");
            }
            if (request.getStatus() != LetterRequestStatus.REQUESTED) {
                throw new IllegalArgumentException("That request has already been dealt with");
            }
        }
        Long templateId = req.templateId() != null ? req.templateId() : request == null ? null : request.getTemplate().getId();
        LetterTemplate template = templateId == null ? null : findTemplate(templateId);

        Instant now = Instant.now(clock);
        IssuedLetter letter = IssuedLetter.builder()
                .referenceNo(nextReference(now))
                .verificationCode(newCode())
                .staffProfile(staff)
                .template(template)
                .heading(req.heading().trim())
                .addressee(blankToNull(req.addressee()))
                .body(req.body().strip())
                .closing(req.closing().trim())
                .signatoryName(req.signatoryName().trim())
                .signatoryTitle(req.signatoryTitle().trim())
                .issuedBy(by.getUsername())
                .issuedAt(now)
                .build();
        letter = letters.save(letter);

        if (request != null) {
            request.setStatus(LetterRequestStatus.ISSUED);
            request.setIssuedLetter(letter);
            request.setDecidedBy(by.getUsername());
            request.setDecidedAt(now);
        }
        if (staff.getUser() != null) {
            notifications.notify(staff.getUser(), "Your letter \"" + letter.getHeading() + "\" (" + letter.getReferenceNo()
                    + ") is ready to download", "/my-letters");
        }
        return toResponse(letter);
    }

    @Transactional(readOnly = true)
    public List<LetterResponse> issued(Long staffProfileId) {
        List<IssuedLetter> list = staffProfileId == null
                ? letters.findTop200ByOrderByIssuedAtDesc()
                : letters.findByStaffProfileOrderByIssuedAtDesc(findStaff(staffProfileId));
        return list.stream().map(LetterService::toResponse).toList();
    }

    @Transactional
    public LetterResponse revoke(Long id, RevokeRequest req, User by) {
        IssuedLetter letter = findLetter(id);
        if (letter.isRevoked()) throw new IllegalArgumentException("This letter has already been revoked");
        letter.setRevokedAt(Instant.now(clock));
        letter.setRevokedBy(by.getUsername());
        letter.setRevokeReason(req.reason().trim());
        if (letter.getStaffProfile().getUser() != null) {
            notifications.notify(letter.getStaffProfile().getUser(), "Your letter " + letter.getReferenceNo()
                    + " has been withdrawn: " + letter.getRevokeReason(), "/my-letters");
        }
        return toResponse(letter);
    }

    @Transactional(readOnly = true)
    public NamedPdf pdf(Long id) {
        return toPdf(findLetter(id));
    }

    @Transactional(readOnly = true)
    public NamedPdf myPdf(Long id, User user) {
        IssuedLetter letter = findLetter(id);
        StaffProfile mine = staffProfiles.findByUser(user).orElse(null);
        if (mine == null || !letter.getStaffProfile().getId().equals(mine.getId())) {
            throw new AccessDeniedException("This letter is not yours");
        }
        return toPdf(letter);
    }

    public record NamedPdf(String fileName, byte[] bytes) {}

    private NamedPdf toPdf(IssuedLetter letter) {
        Branding b = branding.branding();
        byte[] logo = null;
        try {
            var l = branding.logo();
            if ("image/png".equals(l.contentType()) || "image/jpeg".equals(l.contentType())) logo = l.bytes();
        } catch (NoSuchElementException ignored) {
            // no logo uploaded
        }
        byte[] bytes = LetterPdf.render(letter, b, logo, verifyUrl(letter.getVerificationCode()), clock.getZone());
        String file = letter.getReferenceNo().replaceAll("[^A-Za-z0-9]+", "-") + ".pdf";
        return new NamedPdf(file, bytes);
    }

    String verifyUrl(String code) {
        return mail.getAppUrl().replaceAll("/+$", "") + "/verify/" + code;
    }

    // ---- staff self-service ----

    @Transactional(readOnly = true)
    public MyLetters mine(User user) {
        StaffProfile staff = staffProfiles.findByUser(user).orElse(null);
        List<RequestableTemplate> requestable = templates.findBySelfServiceTrueAndActiveTrueOrderByNameAsc().stream()
                .map(t -> new RequestableTemplate(t.getId(), t.getName(), t.getHeading())).toList();
        if (staff == null) return new MyLetters(List.of(), List.of(), requestable);
        return new MyLetters(
                letters.findByStaffProfileOrderByIssuedAtDesc(staff).stream().map(LetterService::toResponse).toList(),
                requests.findByStaffProfileOrderByCreatedAtDesc(staff).stream().map(LetterService::toResponse).toList(),
                requestable);
    }

    @Transactional
    public RequestResponse request(StaffRequest req, User user) {
        StaffProfile staff = staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
        if (staff.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("Letters can only be requested by current staff");
        }
        LetterTemplate t = findTemplate(req.templateId());
        if (!t.isSelfService() || !t.isActive()) throw new IllegalArgumentException("This letter cannot be requested online");
        if (requests.existsByStaffProfileAndTemplate_IdAndStatus(staff, t.getId(), LetterRequestStatus.REQUESTED)) {
            throw new IllegalArgumentException("You already have a request for this letter waiting with HR");
        }
        LetterRequest r = requests.save(LetterRequest.builder()
                .staffProfile(staff).template(t)
                .purpose(req.purpose().trim())
                .addressee(blankToNull(req.addressee()))
                .build());
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, LetterRenderer.fullName(staff) + " asked for a " + t.getName().toLowerCase(Locale.ROOT), "/letters");
        }
        return toResponse(r);
    }

    @Transactional
    public RequestResponse cancel(Long id, User user) {
        LetterRequest r = findRequest(id);
        StaffProfile mine = staffProfiles.findByUser(user).orElse(null);
        if (mine == null || !r.getStaffProfile().getId().equals(mine.getId())) throw new AccessDeniedException("This request is not yours");
        if (r.getStatus() != LetterRequestStatus.REQUESTED) throw new IllegalArgumentException("Only a waiting request can be withdrawn");
        r.setStatus(LetterRequestStatus.CANCELLED);
        r.setDecidedAt(Instant.now(clock));
        return toResponse(r);
    }

    // ---- HR: requests ----

    @Transactional(readOnly = true)
    public List<RequestResponse> requests(List<LetterRequestStatus> statuses) {
        List<LetterRequest> list = statuses == null || statuses.isEmpty()
                ? requests.findTop200ByOrderByCreatedAtDesc()
                : requests.findByStatusInOrderByCreatedAtAsc(statuses);
        return list.stream().map(LetterService::toResponse).toList();
    }

    @Transactional
    public RequestResponse decline(Long id, DeclineRequest req, User by) {
        LetterRequest r = findRequest(id);
        if (r.getStatus() != LetterRequestStatus.REQUESTED) throw new IllegalArgumentException("That request has already been dealt with");
        r.setStatus(LetterRequestStatus.DECLINED);
        r.setDecisionComment(req.comment().trim());
        r.setDecidedBy(by.getUsername());
        r.setDecidedAt(Instant.now(clock));
        if (r.getStaffProfile().getUser() != null) {
            notifications.notify(r.getStaffProfile().getUser(), "Your request for a " + r.getTemplate().getName().toLowerCase(Locale.ROOT)
                    + " was declined: " + r.getDecisionComment(), "/my-letters");
        }
        return toResponse(r);
    }

    @Transactional(readOnly = true)
    public long countRequested() { return requests.countByStatus(LetterRequestStatus.REQUESTED); }

    // ---- public verification ----

    @Transactional(readOnly = true)
    public Verification verify(String rawCode) {
        String institution = branding.branding().name();
        String code = rawCode == null ? "" : rawCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        Optional<IssuedLetter> found = code.length() == CODE_LENGTH ? letters.findByVerificationCode(code) : Optional.empty();
        if (found.isEmpty()) return new Verification(false, "NOT_FOUND", null, null, null, null, null, institution);
        IssuedLetter l = found.get();
        return new Verification(!l.isRevoked(), l.isRevoked() ? "REVOKED" : "VALID", l.getReferenceNo(), l.getHeading(),
                LetterRenderer.fullName(l.getStaffProfile()), l.getIssuedAt(), l.getRevokedAt(), institution);
    }

    // ---- helpers ----

    String nextReference(Instant now) {
        String prefix = branding.branding().shortName() == null ? "" : branding.branding().shortName().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (prefix.isEmpty()) prefix = "UNI";
        if (prefix.length() > 12) prefix = prefix.substring(0, 12);
        int year = now.atZone(clock.getZone()).getYear();
        return String.format("%s/HR/%d/%05d", prefix, year, letters.nextSerial());
    }

    String newCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            if (!letters.existsByVerificationCode(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not create a unique verification code");
    }

    private LetterTemplate findTemplate(Long id) {
        return templates.findById(id).orElseThrow(() -> new NoSuchElementException("Letter template not found"));
    }

    private IssuedLetter findLetter(Long id) {
        return letters.findById(id).orElseThrow(() -> new NoSuchElementException("Letter not found"));
    }

    private LetterRequest findRequest(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Letter request not found"));
    }

    private StaffProfile findStaff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    static TemplateResponse toResponse(LetterTemplate t) {
        return new TemplateResponse(t.getId(), t.getCode(), t.getName(), t.getHeading(), t.getAddressee(), t.getBody(),
                t.getClosing(), t.isSelfService(), t.isActive());
    }

    static LetterResponse toResponse(IssuedLetter l) {
        StaffProfile s = l.getStaffProfile();
        return new LetterResponse(l.getId(), l.getReferenceNo(), l.getVerificationCode(), s.getId(), LetterRenderer.fullName(s),
                s.getStaffNumber(), l.getTemplate() == null ? null : l.getTemplate().getName(), l.getHeading(), l.getAddressee(),
                l.getBody(), l.getClosing(), l.getSignatoryName(), l.getSignatoryTitle(), l.getIssuedBy(), l.getIssuedAt(),
                l.getRevokedAt(), l.getRevokeReason());
    }

    static RequestResponse toResponse(LetterRequest r) {
        StaffProfile s = r.getStaffProfile();
        return new RequestResponse(r.getId(), s.getId(), LetterRenderer.fullName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), r.getTemplate().getId(), r.getTemplate().getName(),
                r.getPurpose(), r.getAddressee(), r.getStatus(), r.getDecisionComment(), r.getCreatedAt(), r.getDecidedAt(),
                r.getIssuedLetter() == null ? null : r.getIssuedLetter().getId());
    }
}
