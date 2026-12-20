package com.uniservice.travel.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.travel.dto.TravelDtos.*;
import com.uniservice.travel.entity.*;
import com.uniservice.travel.repository.TravelRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Duty travel. A request goes to the traveller's head of unit (found the way leave finds its approver), then to HR or
 * finance (TRAVEL_MANAGE) for the final decision. After the trip the traveller files a report within
 * {@value #REPORT_DAYS} days of coming back.
 */
@Service
@RequiredArgsConstructor
public class TravelService {

    public static final int REPORT_DAYS = 14;
    static final String MANAGE = "TRAVEL_MANAGE";
    private static final List<String> HR_ROLES = List.of("HR_ADMIN", "FINANCE_OFFICER");

    private final TravelRequestRepository requests;
    private final StaffProfileRepository staffProfiles;
    private final LeaveRequestRepository leaves;
    private final OrgUnitRepository orgUnits;
    private final UserRepository users;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- traveller ----

    @Transactional(readOnly = true)
    public List<TravelResponse> mine(User user) {
        return toResponses(requests.findByStaffProfileOrderByDepartureDateDescIdDesc(myProfile(user)));
    }

    @Transactional
    public TravelResponse create(User user, TravelInput in, MultipartFile document) {
        StaffProfile me = myProfile(user);
        if (in.returnDate().isBefore(in.departureDate())) throw new IllegalArgumentException("The return date cannot be before the departure date");
        if (in.departureDate().isBefore(today())) throw new IllegalArgumentException("The trip cannot start in the past");
        List<TravelCostLine> lines = in.costLines().stream()
                .map(l -> new TravelCostLine(l.category(), blankToNull(l.description()), money(l.amount())))
                .toList();
        BigDecimal total = lines.stream().map(TravelCostLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) throw new IllegalArgumentException("Enter the estimated cost of the trip");

        StoredDocument stored = document == null || document.isEmpty() ? null : storage.store(document, user);
        Optional<User> head = headFor(me);
        TravelRequest r = requests.save(TravelRequest.builder()
                .staffProfile(me)
                .purpose(in.purpose())
                .purposeDetails(in.purposeDetails().trim())
                .destination(in.destination().trim())
                .international(in.international())
                .departureDate(in.departureDate())
                .returnDate(in.returnDate())
                .transportMode(in.transportMode())
                .fundingSource(in.fundingSource().trim())
                .estimatedCost(total)
                .costLines(new ArrayList<>(lines))
                .supportingDocument(stored)
                .headApprover(head.orElse(null))
                .status(head.isPresent() ? TravelStatus.PENDING_HEAD : TravelStatus.PENDING_HR)
                .build());
        String who = displayName(user);
        if (head.isPresent()) {
            notifications.notify(head.get(), who + " has asked to travel to " + r.getDestination() + ". It awaits your review.", "/travel/approvals");
        } else {
            notifyHr(who + " has asked to travel to " + r.getDestination() + " (no head of unit on record).");
        }
        return toResponse(r, overlaps(r));
    }

    @Transactional
    public TravelResponse withdraw(Long id, User user) {
        TravelRequest r = find(id);
        requireOwner(r, user);
        if (!isPending(r)) throw new IllegalArgumentException("A decision has already been made on this request");
        r.setStatus(TravelStatus.WITHDRAWN);
        r.setWithdrawnAt(clock.instant());
        return toResponse(r, overlaps(r));
    }

    @Transactional
    public TravelResponse submitReport(Long id, User user, String summary, BigDecimal actualCost, MultipartFile document) {
        TravelRequest r = find(id);
        requireOwner(r, user);
        if (r.getStatus() != TravelStatus.APPROVED) throw new IllegalArgumentException("Only an approved trip needs a report");
        if (r.hasReport()) throw new IllegalArgumentException("You have already filed the report for this trip");
        if (today().isBefore(r.getReturnDate())) throw new IllegalArgumentException("File the report once you are back, from " + r.getReturnDate());
        if (summary == null || summary.isBlank()) throw new IllegalArgumentException("Write a short summary of the trip");
        if (summary.trim().length() > 4000) throw new IllegalArgumentException("Keep the summary to 4000 characters");
        if (actualCost == null || actualCost.signum() < 0) throw new IllegalArgumentException("Enter what the trip actually cost");
        r.setReportSummary(summary.trim());
        r.setReportActualCost(money(actualCost));
        if (document != null && !document.isEmpty()) r.setReportDocument(storage.store(document, user));
        r.setReportSubmittedAt(clock.instant());
        return toResponse(r, overlaps(r));
    }

    // ---- head of unit ----

    @Transactional(readOnly = true)
    public List<TravelResponse> headQueue(User user) {
        return toResponses(requests.findByStatusAndHeadApproverOrderByCreatedAtAsc(TravelStatus.PENDING_HEAD, user));
    }

    @Transactional
    public TravelResponse headDecide(Long id, Decision d, User user) {
        TravelRequest r = find(id);
        if (isOwner(r, user)) throw new AccessDeniedException("You cannot decide your own travel request");
        if (r.getHeadApprover() == null || !r.getHeadApprover().getId().equals(user.getId())) {
            throw new AccessDeniedException("Only the traveller's head of unit can review this request");
        }
        if (r.getStatus() != TravelStatus.PENDING_HEAD) throw new IllegalArgumentException("This request is no longer waiting for the head of unit");
        String by = displayName(user);
        r.setHeadDecidedBy(by);
        r.setHeadDecidedAt(clock.instant());
        r.setHeadComment(blankToNull(d.comment()));
        User traveller = r.getStaffProfile().getUser();
        if (d.approve()) {
            BigDecimal amount = approvedAmount(d.amount(), r.getEstimatedCost(), r);
            r.setHeadAmount(amount);
            r.setStatus(TravelStatus.PENDING_HR);
            notifyHr(staffName(r.getStaffProfile()) + "'s trip to " + r.getDestination() + " was approved by " + by + " and awaits a final decision.");
            if (traveller != null) notifications.notify(traveller, by + " approved your trip to " + r.getDestination() + ". It now goes to HR/finance.", "/my-travel");
        } else {
            requireReason(d);
            r.setStatus(TravelStatus.REJECTED);
            if (traveller != null) notifications.notify(traveller, by + " did not approve your trip to " + r.getDestination() + ": " + r.getHeadComment(), "/my-travel");
        }
        return toResponse(r, overlaps(r));
    }

    // ---- HR / finance ----

    @Transactional
    public TravelResponse finalDecide(Long id, Decision d, User user) {
        TravelRequest r = find(id);
        if (isOwner(r, user)) throw new AccessDeniedException("You cannot decide your own travel request");
        if (r.getStatus() == TravelStatus.PENDING_HEAD) throw new IllegalArgumentException("The head of unit has not reviewed this request yet");
        if (r.getStatus() != TravelStatus.PENDING_HR) throw new IllegalArgumentException("A decision has already been made on this request");
        String by = displayName(user);
        r.setFinalDecidedBy(by);
        r.setFinalDecidedAt(clock.instant());
        r.setFinalComment(blankToNull(d.comment()));
        User traveller = r.getStaffProfile().getUser();
        if (d.approve()) {
            BigDecimal amount = approvedAmount(d.amount(), r.getHeadAmount() != null ? r.getHeadAmount() : r.getEstimatedCost(), r);
            r.setApprovedAmount(amount);
            r.setStatus(TravelStatus.APPROVED);
            if (traveller != null) notifications.notify(traveller, "Your trip to " + r.getDestination() + " is approved for " + naira(amount)
                    + ". File your trip report within " + REPORT_DAYS + " days of coming back.", "/my-travel");
        } else {
            requireReason(d);
            r.setStatus(TravelStatus.REJECTED);
            if (traveller != null) notifications.notify(traveller, "HR/finance did not approve your trip to " + r.getDestination() + ": " + r.getFinalComment(), "/my-travel");
        }
        return toResponse(r, overlaps(r));
    }

    @Transactional(readOnly = true)
    public ManageList manage(TravelStatus status, Long unitId, LocalDate from, LocalDate to) {
        List<TravelRequest> found = requests.findTop1000ByOrderByDepartureDateDescIdDesc().stream()
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> unitId == null || inUnit(r.getStaffProfile(), unitId))
                .filter(r -> from == null || !r.getReturnDate().isBefore(from))
                .filter(r -> to == null || !r.getDepartureDate().isAfter(to))
                .toList();
        List<TravelResponse> out = toResponses(found);
        BigDecimal estimated = BigDecimal.ZERO, approved = BigDecimal.ZERO, actual = BigDecimal.ZERO;
        for (TravelRequest r : found) {
            estimated = estimated.add(r.getEstimatedCost());
            if (r.getStatus() == TravelStatus.APPROVED && r.getApprovedAmount() != null) approved = approved.add(r.getApprovedAmount());
            if (r.getReportActualCost() != null) actual = actual.add(r.getReportActualCost());
        }
        return new ManageList(out, new Totals(found.size(), estimated, approved, actual));
    }

    @Transactional(readOnly = true)
    public List<TravelResponse> overdueReports() {
        return toResponses(overdue());
    }

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public long countAwaitingFinal() { return requests.countByStatus(TravelStatus.PENDING_HR); }

    // ---- shared ----

    @Transactional(readOnly = true)
    public TravelResponse get(Long id, User user, boolean manager) {
        TravelRequest r = find(id);
        requireCanSee(r, user, manager);
        return toResponse(r, overlaps(r));
    }

    /** The supporting document ({@code report=false}) or the trip report's file, for someone allowed to see the request. */
    @Transactional(readOnly = true)
    public StoredDocument file(Long id, boolean report, User user, boolean manager) {
        TravelRequest r = find(id);
        requireCanSee(r, user, manager);
        StoredDocument doc = report ? r.getReportDocument() : r.getSupportingDocument();
        if (doc == null) throw new NoSuchElementException("No file was attached");
        doc.getOriginalFilename(); // load it inside the transaction
        return doc;
    }

    /** What travel puts in "Waiting for you": reports to file, the head's queue and, for HR/finance, theirs. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(p -> requests.findByStaffProfileOrderByDepartureDateDescIdDesc(p).stream()
                .filter(r -> r.getStatus() == TravelStatus.APPROVED && !r.hasReport() && !today.isBefore(r.getReturnDate()))
                .forEach(r -> out.add(PendingAction.item("Travel", "File your trip report: " + r.getDestination(),
                        "Due within " + REPORT_DAYS + " days of returning on " + r.getReturnDate(), "/my-travel",
                        reportDue(r), today))));
        long toReview = requests.countByStatusAndHeadApprover(TravelStatus.PENDING_HEAD, user);
        if (toReview > 0) out.add(PendingAction.queue("Travel", "Travel requests to review", "/travel/approvals", toReview));
        if (authorities.contains(MANAGE)) {
            long finals = countAwaitingFinal();
            if (finals > 0) out.add(PendingAction.queue("Travel", "Travel requests for a final decision", "/travel/manage", finals));
            long late = overdue().size();
            if (late > 0) out.add(PendingAction.queue("Travel", "Overdue trip reports", "/travel/manage", late));
        }
        return out;
    }

    // ---- helpers ----

    private List<TravelRequest> overdue() {
        return requests.findByStatusAndReportSubmittedAtIsNullAndReturnDateBeforeOrderByReturnDateAsc(
                TravelStatus.APPROVED, today().minusDays(REPORT_DAYS));
    }

    static LocalDate reportDue(TravelRequest r) { return r.getReturnDate().plusDays(REPORT_DAYS); }

    /** The head of the traveller's unit, or of the nearest unit above with a head who is not the traveller. */
    Optional<User> headFor(StaffProfile profile) {
        Long self = profile.getUser() == null ? null : profile.getUser().getId();
        for (OrgUnit unit = profile.getOrgUnit(); unit != null; unit = unit.getParent()) {
            User head = unit.getHead();
            if (head != null && !head.getId().equals(self)) return Optional.of(head);
        }
        return Optional.empty();
    }

    private static boolean inUnit(StaffProfile s, Long unitId) {
        for (OrgUnit unit = s.getOrgUnit(); unit != null; unit = unit.getParent()) {
            if (unitId.equals(unit.getId())) return true;
        }
        return false;
    }

    private BigDecimal approvedAmount(BigDecimal given, BigDecimal fallback, TravelRequest r) {
        BigDecimal amount = given == null ? fallback : money(given);
        if (amount.signum() <= 0) throw new IllegalArgumentException("The approved amount must be more than zero");
        if (amount.compareTo(r.getEstimatedCost()) > 0) {
            throw new IllegalArgumentException("The approved amount cannot be more than the " + naira(r.getEstimatedCost()) + " asked for");
        }
        return amount;
    }

    private static void requireReason(Decision d) {
        if (d.comment() == null || d.comment().isBlank()) throw new IllegalArgumentException("Give a reason for not approving");
    }

    private void requireCanSee(TravelRequest r, User user, boolean manager) {
        if (manager || isOwner(r, user)) return;
        if (r.getHeadApprover() != null && r.getHeadApprover().getId().equals(user.getId())) return;
        throw new AccessDeniedException("You cannot see this travel request");
    }

    private void requireOwner(TravelRequest r, User user) {
        if (!isOwner(r, user)) throw new AccessDeniedException("This travel request is not yours");
    }

    private static boolean isOwner(TravelRequest r, User user) {
        User owner = r.getStaffProfile().getUser();
        return owner != null && owner.getId().equals(user.getId());
    }

    private static boolean isPending(TravelRequest r) {
        return r.getStatus() == TravelStatus.PENDING_HEAD || r.getStatus() == TravelStatus.PENDING_HR;
    }

    private void notifyHr(String message) {
        Map<Long, User> recipients = new LinkedHashMap<>();
        for (String role : HR_ROLES) for (User u : users.findByRoles_NameAndEnabledTrue(role)) recipients.putIfAbsent(u.getId(), u);
        recipients.values().forEach(u -> notifications.notify(u, message, "/travel/manage"));
    }

    /** Approved leave of each traveller, read once per person, matched to the trips that overlap it. */
    private List<TravelResponse> toResponses(List<TravelRequest> list) {
        Map<Long, List<LeaveRequest>> leaveByStaff = new HashMap<>();
        return list.stream().map(r -> {
            List<LeaveRequest> approved = leaveByStaff.computeIfAbsent(r.getStaffProfile().getId(),
                    k -> leaves.findByStaffProfileAndStatusIn(r.getStaffProfile(), List.of(LeaveStatus.APPROVED)));
            return toResponse(r, overlapping(r, approved));
        }).toList();
    }

    private List<LeaveOverlap> overlaps(TravelRequest r) {
        return overlapping(r, leaves.findByStaffProfileAndStatusIn(r.getStaffProfile(), List.of(LeaveStatus.APPROVED)));
    }

    static List<LeaveOverlap> overlapping(TravelRequest r, List<LeaveRequest> approvedLeave) {
        return approvedLeave.stream()
                .filter(l -> !l.getStartDate().isAfter(r.getReturnDate()) && !l.getEndDate().isBefore(r.getDepartureDate()))
                .map(l -> new LeaveOverlap(l.getId(), l.getLeaveType() == null ? null : l.getLeaveType().name(), l.getStartDate(), l.getEndDate()))
                .toList();
    }

    private TravelResponse toResponse(TravelRequest r, List<LeaveOverlap> overlaps) {
        StaffProfile s = r.getStaffProfile();
        boolean awaitingReport = r.getStatus() == TravelStatus.APPROVED && !r.hasReport();
        LocalDate due = r.getStatus() == TravelStatus.APPROVED ? reportDue(r) : null;
        return new TravelResponse(r.getId(), s.getId(), staffName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), r.getPurpose(), r.getPurposeDetails(),
                r.getDestination(), r.isInternational(), r.getDepartureDate(), r.getReturnDate(),
                (int) ChronoUnit.DAYS.between(r.getDepartureDate(), r.getReturnDate()) + 1, r.getTransportMode(),
                r.getFundingSource(), r.getEstimatedCost(),
                r.getCostLines().stream().map(l -> new CostLine(l.getCategory(), l.getDescription(), l.getAmount())).toList(),
                fileInfo(r.getSupportingDocument()), r.getStatus(),
                r.getHeadApprover() == null ? null : displayName(r.getHeadApprover()),
                r.getHeadDecidedBy(), r.getHeadDecidedAt(), r.getHeadAmount(), r.getHeadComment(),
                r.getFinalDecidedBy(), r.getFinalDecidedAt(), r.getApprovedAmount(), r.getFinalComment(),
                r.getCreatedAt(), r.getWithdrawnAt(), due, awaitingReport && today().isAfter(due),
                r.getReportSummary(), r.getReportActualCost(), fileInfo(r.getReportDocument()), r.getReportSubmittedAt(),
                overlaps);
    }

    private static FileInfo fileInfo(StoredDocument d) {
        return d == null ? null : new FileInfo(d.getOriginalFilename(), d.getSizeBytes());
    }

    private static BigDecimal money(BigDecimal v) { return v.setScale(2, java.math.RoundingMode.HALF_UP); }

    static String naira(BigDecimal amount) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.UK);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "₦" + f.format(amount);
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

    private TravelRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Travel request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
