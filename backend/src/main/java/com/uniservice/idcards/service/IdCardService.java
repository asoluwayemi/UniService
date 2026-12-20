package com.uniservice.idcards.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.idcards.dto.IdCardDtos.*;
import com.uniservice.idcards.entity.*;
import com.uniservice.idcards.repository.IdCardRepository;
import com.uniservice.idcards.repository.IdCardRequestRepository;
import com.uniservice.idcards.repository.StaffPhotoRepository;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class IdCardService {

    static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 12;
    static final int DEFAULT_VALID_YEARS = 5;
    static final int MAX_VALID_YEARS = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final IdCardRepository cards;
    private final IdCardRequestRepository requests;
    private final StaffPhotoRepository photos;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final BrandingService branding;
    private final NotificationService notifications;
    private final MailProperties mail;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyCards mine(User user) {
        StaffProfile me = myProfile(user);
        return new MyCards(
                cards.findByStaffProfileOrderByIssuedOnDescIdDesc(me).stream().map(this::toResponse).toList(),
                requests.findByStaffProfileOrderByCreatedAtDesc(me).stream().map(IdCardService::toResponse).toList(),
                photos.existsByStaffProfile(me));
    }

    @Transactional
    public RequestResponse request(User user, IdCardRequestReason reason, String note, MultipartFile photo) {
        if (reason == null) throw new IllegalArgumentException("Say why you need a card");
        StaffProfile me = myProfile(user);
        if (requests.existsByStaffProfileAndStatus(me, IdCardRequestStatus.REQUESTED)) {
            throw new IllegalArgumentException("You already have a card request with HR");
        }
        List<IdCard> active = cards.findByStaffProfileAndStatus(me, IdCardStatus.ACTIVE);
        if (reason == IdCardRequestReason.FIRST_CARD && !active.isEmpty()) {
            throw new IllegalArgumentException("You already have a card; choose why you need a new one");
        }
        byte[] newPhoto = photo == null || photo.isEmpty() ? null : PassportPhoto.normalise(bytes(photo));
        if (newPhoto == null && !photos.existsByStaffProfile(me)) {
            throw new IllegalArgumentException("HR has no photo of you yet; add a passport photo to your request");
        }
        if (reason == IdCardRequestReason.LOST) {
            // Stop a lost card straight away so nobody else can use it while the new one is made.
            Instant now = clock.instant();
            for (IdCard c : active) end(c, IdCardStatus.LOST, "Reported lost by the holder", displayName(user), now);
        }
        IdCardRequest r = requests.save(IdCardRequest.builder()
                .staffProfile(me)
                .reason(reason)
                .note(blankToNull(note))
                .photo(newPhoto)
                .photoContentType(newPhoto == null ? null : "image/jpeg")
                .build());
        String message = displayName(user) + " has asked for " + (active.isEmpty() ? "an ID card" : "a replacement ID card")
                + (reason == IdCardRequestReason.LOST ? " (card reported lost)" : "");
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) notifications.notify(hr, message, "/id-cards");
        return toResponse(r);
    }

    @Transactional
    public RequestResponse cancel(Long id, User user) {
        IdCardRequest r = findRequest(id);
        if (!r.getStaffProfile().getId().equals(myProfile(user).getId())) throw new AccessDeniedException("This request is not yours");
        if (r.getStatus() != IdCardRequestStatus.REQUESTED) throw new IllegalArgumentException("This request has already been dealt with");
        r.setStatus(IdCardRequestStatus.CANCELLED);
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(displayName(user));
        return toResponse(r);
    }

    @Transactional(readOnly = true)
    public byte[] myPhoto(User user) {
        return photos.findByStaffProfile(myProfile(user)).map(StaffPhoto::getPhoto)
                .orElseThrow(() -> new NoSuchElementException("HR has no photo of you yet"));
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        Set<Long> withPhoto = new HashSet<>(photos.staffIdsWithPhoto());
        Map<Long, String> activeCard = new HashMap<>();
        for (IdCard c : cards.findByStatus(IdCardStatus.ACTIVE)) activeCard.put(c.getStaffProfile().getId(), c.getCardNumber());
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), staffName(s), s.getStaffNumber(), s.getDesignation(),
                        s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), withPhoto.contains(s.getId()),
                        activeCard.get(s.getId()), suggestedExpiry(s)))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Five years from today, or the end of a fixed-term contract if that comes first. */
    LocalDate suggestedExpiry(StaffProfile s) {
        LocalDate fiveYears = today().plusYears(DEFAULT_VALID_YEARS);
        LocalDate contractEnd = s.getContractEndDate();
        return contractEnd != null && contractEnd.isAfter(today()) && contractEnd.isBefore(fiveYears) ? contractEnd : fiveYears;
    }

    @Transactional
    public void uploadPhoto(Long staffId, MultipartFile file) {
        savePhoto(findStaff(staffId), PassportPhoto.normalise(bytes(file)));
    }

    @Transactional(readOnly = true)
    public byte[] photo(Long staffId) {
        return photos.findByStaffProfile(findStaff(staffId)).map(StaffPhoto::getPhoto)
                .orElseThrow(() -> new NoSuchElementException("No photo on file"));
    }

    @Transactional(readOnly = true)
    public byte[] requestPhoto(Long requestId) {
        IdCardRequest r = findRequest(requestId);
        if (!r.hasPhoto()) throw new NoSuchElementException("This request has no photo");
        return r.getPhoto();
    }

    @Transactional
    public CardResponse issue(IssueRequest req, User user) {
        StaffProfile staff = findStaff(req.staffProfileId());
        if (staff.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This person has left the university");
        }
        IdCardRequest request = req.requestId() == null ? null : findRequest(req.requestId());
        if (request != null) {
            if (!request.getStaffProfile().getId().equals(staff.getId())) throw new IllegalArgumentException("That request is from another member of staff");
            if (request.getStatus() != IdCardRequestStatus.REQUESTED) throw new IllegalArgumentException("That request has already been dealt with");
        }
        LocalDate today = today();
        if (!req.expiresOn().isAfter(today)) throw new IllegalArgumentException("The expiry date must be in the future");
        if (req.expiresOn().isAfter(today.plusYears(MAX_VALID_YEARS))) {
            throw new IllegalArgumentException("A card can be valid for at most " + MAX_VALID_YEARS + " years");
        }
        if (request != null && request.hasPhoto()) savePhoto(staff, request.getPhoto());
        byte[] photo = photos.findByStaffProfile(staff).map(StaffPhoto::getPhoto)
                .orElseThrow(() -> new IllegalArgumentException("Upload a passport photo before issuing a card"));

        Instant now = clock.instant();
        String number = nextCardNumber();
        String by = displayName(user);
        for (IdCard old : cards.findByStaffProfileAndStatus(staff, IdCardStatus.ACTIVE)) {
            end(old, IdCardStatus.REPLACED, "Replaced by card " + number, by, now);
        }
        IdCard card = cards.save(IdCard.builder()
                .cardNumber(number)
                .verificationCode(newCode())
                .staffProfile(staff)
                .staffName(staffName(staff))
                .staffNumber(staff.getStaffNumber())
                .designation(staff.getDesignation())
                .unitName(staff.getOrgUnit() == null ? null : staff.getOrgUnit().getName())
                .category(staff.getCategory())
                .photo(photo)
                .issuedOn(today)
                .expiresOn(req.expiresOn())
                .issuedBy(by)
                .build());
        if (request != null) {
            request.setStatus(IdCardRequestStatus.ISSUED);
            request.setIssuedCard(card);
            request.setDecidedAt(now);
            request.setDecidedBy(by);
        }
        if (staff.getUser() != null) {
            notifications.notify(staff.getUser(), "Your ID card " + number + " is ready. Collect it from HR.", "/my-id-card");
        }
        return toResponse(card);
    }

    @Transactional(readOnly = true)
    public List<CardResponse> list(Long staffId) {
        List<IdCard> found = staffId == null ? cards.findTop300ByOrderByIdDesc()
                : cards.findByStaffProfileOrderByIssuedOnDescIdDesc(findStaff(staffId));
        return found.stream().map(this::toResponse).toList();
    }

    @Transactional
    public CardResponse endCard(Long id, EndRequest req, User user) {
        if (req.status() != IdCardStatus.LOST && req.status() != IdCardStatus.CANCELLED) {
            throw new IllegalArgumentException("A card can be marked lost or cancelled");
        }
        IdCard card = findCard(id);
        if (card.getStatus() != IdCardStatus.ACTIVE) throw new IllegalArgumentException("This card has already been stopped");
        end(card, req.status(), req.reason().trim(), displayName(user), clock.instant());
        User holder = card.getStaffProfile().getUser();
        if (holder != null) {
            notifications.notify(holder, "Your ID card " + card.getCardNumber() + " has been "
                    + (req.status() == IdCardStatus.LOST ? "marked as lost" : "cancelled") + " by HR.", "/my-id-card");
        }
        return toResponse(card);
    }

    @Transactional(readOnly = true)
    public NamedPdf pdf(Long id) {
        IdCard card = findCard(id);
        byte[] logo = null;
        try {
            var l = branding.logo();
            if ("image/png".equals(l.contentType()) || "image/jpeg".equals(l.contentType())) logo = l.bytes();
        } catch (NoSuchElementException ignored) {
            // no logo uploaded
        }
        byte[] bytes = IdCardPdf.render(card, branding.branding(), logo, verifyUrl(card.getVerificationCode()));
        return new NamedPdf("ID-card-" + card.getCardNumber().replaceAll("[^A-Za-z0-9]+", "-") + ".pdf", bytes);
    }

    public record NamedPdf(String fileName, byte[] bytes) {}

    @Transactional(readOnly = true)
    public List<RequestResponse> requests(Collection<IdCardRequestStatus> statuses) {
        List<IdCardRequest> found = statuses == null || statuses.isEmpty() ? requests.findTop200ByOrderByCreatedAtDesc()
                : requests.findByStatusInOrderByCreatedAtAsc(statuses);
        return found.stream().map(IdCardService::toResponse).toList();
    }

    @Transactional
    public RequestResponse decline(Long id, String reason, User user) {
        IdCardRequest r = findRequest(id);
        if (r.getStatus() != IdCardRequestStatus.REQUESTED) throw new IllegalArgumentException("This request has already been dealt with");
        r.setStatus(IdCardRequestStatus.DECLINED);
        r.setDecisionComment(reason.trim());
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(displayName(user));
        User holder = r.getStaffProfile().getUser();
        if (holder != null) notifications.notify(holder, "HR declined your ID card request: " + reason.trim(), "/my-id-card");
        return toResponse(r);
    }

    public long countRequested() { return requests.countByStatus(IdCardRequestStatus.REQUESTED); }

    // ---- anyone: check a card ----

    @Transactional(readOnly = true)
    public Verification verify(String rawCode) {
        String institution = branding.branding().name();
        Optional<IdCard> found = lookup(rawCode);
        if (found.isEmpty()) return new Verification("NOT_FOUND", false, null, null, null, null, null, null, institution, false);
        IdCard c = found.get();
        String status = statusOf(c);
        boolean valid = "VALID".equals(status);
        return new Verification(status, valid, c.getCardNumber(), c.getStaffName(), c.getStaffNumber(), c.getDesignation(),
                c.getUnitName(), c.getExpiresOn(), institution, valid);
    }

    /** The card's photo, only while the card is valid, so the person checking can compare faces. */
    @Transactional(readOnly = true)
    public byte[] verifyPhoto(String rawCode) {
        IdCard c = lookup(rawCode).filter(card -> card.isValidOn(today()))
                .orElseThrow(() -> new NoSuchElementException("No valid card has this code"));
        return c.getPhoto();
    }

    private Optional<IdCard> lookup(String rawCode) {
        String code = rawCode == null ? "" : rawCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return code.length() == CODE_LENGTH ? cards.findByVerificationCode(code) : Optional.empty();
    }

    private String statusOf(IdCard c) {
        if (c.getStatus() != IdCardStatus.ACTIVE) return c.getStatus().name();
        return c.getExpiresOn().isBefore(today()) ? "EXPIRED" : "VALID";
    }

    // ---- helpers ----

    String verifyUrl(String code) {
        return mail.getAppUrl().replaceAll("/+$", "") + "/card/" + code;
    }

    private void end(IdCard card, IdCardStatus status, String reason, String by, Instant at) {
        card.setStatus(status);
        card.setEndReason(reason);
        card.setEndedBy(by);
        card.setEndedAt(at);
    }

    private void savePhoto(StaffProfile staff, byte[] jpeg) {
        StaffPhoto p = photos.findByStaffProfile(staff).orElseGet(() -> StaffPhoto.builder().staffProfile(staff).build());
        p.setPhoto(jpeg);
        p.setContentType("image/jpeg");
        p.setUpdatedAt(clock.instant());
        photos.save(p);
    }

    String nextCardNumber() {
        String prefix = branding.branding().shortName() == null ? ""
                : branding.branding().shortName().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (prefix.isEmpty()) prefix = "UNI";
        if (prefix.length() > 12) prefix = prefix.substring(0, 12);
        return String.format("%s/ID/%d/%05d", prefix, today().getYear(), cards.nextSerial());
    }

    String newCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int i = 0; i < CODE_LENGTH; i++) sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            if (!cards.existsByVerificationCode(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not create a unique verification code");
    }

    private CardResponse toResponse(IdCard c) {
        String display = c.getStatus() == IdCardStatus.ACTIVE && c.getExpiresOn().isBefore(today()) ? "EXPIRED" : c.getStatus().name();
        return new CardResponse(c.getId(), c.getCardNumber(), c.getVerificationCode(), c.getStaffProfile().getId(),
                c.getStaffName(), c.getStaffNumber(), c.getDesignation(), c.getUnitName(), c.getCategory(), c.getIssuedOn(),
                c.getExpiresOn(), c.getStatus(), display, c.getIssuedBy(), c.getEndedAt(), c.getEndReason());
    }

    private static RequestResponse toResponse(IdCardRequest r) {
        StaffProfile s = r.getStaffProfile();
        return new RequestResponse(r.getId(), s.getId(), staffName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), r.getReason(), r.getNote(), r.hasPhoto(),
                r.getStatus(), r.getDecisionComment(), r.getCreatedAt(), r.getDecidedAt(),
                r.getIssuedCard() == null ? null : r.getIssuedCard().getId());
    }

    private static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose a photo to upload.");
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("The photo could not be read.");
        }
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private StaffProfile findStaff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
    }

    private IdCard findCard(Long id) {
        return cards.findById(id).orElseThrow(() -> new NoSuchElementException("Card not found"));
    }

    private IdCardRequest findRequest(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
