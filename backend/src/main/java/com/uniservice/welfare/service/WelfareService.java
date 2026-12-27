package com.uniservice.welfare.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.welfare.dto.WelfareDtos.*;
import com.uniservice.welfare.entity.*;
import com.uniservice.welfare.repository.WelfareAmountRepository;
import com.uniservice.welfare.repository.WelfareRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Staff welfare grants for life events (bereavement, wedding, childbirth, serious illness, other). Staff, or HR for
 * them, raise a request; the welfare officer approves it at the amount HR set for its type (or another amount, with
 * a reason) or declines it, then records the payment. The staff member is notified at each step.
 */
@Service
@RequiredArgsConstructor
public class WelfareService {

    static final String OFFICER_ROLE = "HR_ADMIN";
    private static final String MY_LINK = "/my-welfare";
    private static final String OFFICER_LINK = "/welfare";

    private final WelfareRequestRepository requests;
    private final WelfareAmountRepository amounts;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final FileStorageService storage;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyWelfare mine(User user) {
        StaffProfile me = staffProfiles.findByUser(user).orElse(null);
        List<WelfareResponse> mine = me == null ? List.of()
                : requests.findByStaffProfileOrderByCreatedAtDescIdDesc(me).stream().map(this::toResponse).toList();
        return new MyWelfare(mine, listAmounts());
    }

    @Transactional
    public WelfareResponse submit(RequestInput in, MultipartFile document, User user) {
        StaffProfile me = staffProfiles.findByUser(user).orElseThrow(() -> new IllegalArgumentException("You have no staff profile"));
        WelfareRequest r = create(me, in, document, user, false);
        notifyOfficers(name(me) + " asked for welfare support: " + in.type().label().toLowerCase(Locale.ROOT) + ".");
        return toResponse(r);
    }

    @Transactional
    public WelfareResponse cancel(Long id, User user) {
        WelfareRequest r = find(id);
        if (!isOwner(r, user)) throw new AccessDeniedException("Not your request");
        if (r.getStatus() != WelfareStatus.SUBMITTED) throw new IllegalArgumentException("Only a request still waiting for a decision can be cancelled");
        r.setStatus(WelfareStatus.CANCELLED);
        touch(r, user);
        return toResponse(requests.save(r));
    }

    @Transactional(readOnly = true)
    public StoredDocument document(Long id, User user, boolean officer) {
        WelfareRequest r = find(id);
        if (!officer && !isOwner(r, user)) throw new AccessDeniedException("Not your request");
        if (r.getDocument() == null) throw new NoSuchElementException("This request has no document");
        return r.getDocument();
    }

    // ---- welfare officer ----

    @Transactional(readOnly = true)
    public List<WelfareResponse> list() {
        return requests.findAllByOrderByCreatedAtDescIdDesc().stream().map(this::toResponse).toList();
    }

    /** HR raises a request for a staff member, for example when the family has told HR of a death. */
    @Transactional
    public WelfareResponse raiseFor(RequestInput in, MultipartFile document, User actor) {
        if (in.staffProfileId() == null) throw new IllegalArgumentException("Choose the staff member the request is for");
        StaffProfile p = staffProfiles.findById(in.staffProfileId()).orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
        WelfareRequest r = create(p, in, document, actor, true);
        notify(r, "HR has raised a welfare request for you (" + in.type().label().toLowerCase(Locale.ROOT) + "). You will be told of the decision.");
        return toResponse(r);
    }

    @Transactional
    public WelfareResponse approve(Long id, ApproveInput in, User actor) {
        WelfareRequest r = decidable(id, actor);
        BigDecimal standard = standardAmount(r.getWelfareType());
        BigDecimal amount = in.amount() != null ? money(in.amount()) : standard;
        if (amount == null) {
            throw new IllegalArgumentException("No standard amount is set for " + r.getWelfareType().label().toLowerCase(Locale.ROOT)
                    + ". Enter the amount to pay.");
        }
        if (standard != null && amount.compareTo(standard) != 0 && (in.note() == null || in.note().isBlank())) {
            throw new IllegalArgumentException("Say why the amount differs from the standard " + naira(standard));
        }
        r.setStatus(WelfareStatus.APPROVED);
        r.setAmount(amount);
        decide(r, in.note(), actor);
        notify(r, "Your welfare request (" + r.getWelfareType().label().toLowerCase(Locale.ROOT) + ") was approved: "
                + naira(amount) + " will be paid to you.");
        return toResponse(requests.save(r));
    }

    @Transactional
    public WelfareResponse decline(Long id, DeclineInput in, User actor) {
        WelfareRequest r = decidable(id, actor);
        r.setStatus(WelfareStatus.DECLINED);
        decide(r, in.note(), actor);
        notify(r, "Your welfare request (" + r.getWelfareType().label().toLowerCase(Locale.ROOT) + ") was not approved: " + in.note().trim());
        return toResponse(requests.save(r));
    }

    @Transactional
    public WelfareResponse recordPayment(Long id, PaymentInput in, User actor) {
        WelfareRequest r = find(id);
        if (r.getStatus() != WelfareStatus.APPROVED) throw new IllegalArgumentException("Only an approved request can be marked as paid");
        if (in.paidOn().isAfter(LocalDate.now(clock))) throw new IllegalArgumentException("The payment date cannot be in the future");
        r.setStatus(WelfareStatus.PAID);
        r.setPaidOn(in.paidOn());
        r.setPaymentReference(in.reference().trim());
        r.setPaidBy(actor.getUsername());
        touch(r, actor);
        notify(r, "Your welfare payment of " + naira(r.getAmount()) + " has been paid (ref " + in.reference().trim() + ").");
        return toResponse(requests.save(r));
    }

    @Transactional(readOnly = true)
    public List<AmountResponse> listAmounts() {
        List<AmountResponse> out = new ArrayList<>();
        for (WelfareType t : WelfareType.values()) out.add(new AmountResponse(t, t.label(), standardAmount(t)));
        return out;
    }

    /** HR sets the standard amount for each type; an amount of zero clears it (decide case by case). */
    @Transactional
    public List<AmountResponse> setAmounts(AmountsInput in, User actor) {
        for (AmountInput a : in.amounts()) {
            WelfareAmount row = amounts.findByWelfareType(a.type()).orElse(null);
            if (a.amount().signum() == 0 || a.type() == WelfareType.OTHER) {
                if (row != null) amounts.delete(row);
                continue;
            }
            if (row == null) {
                row = WelfareAmount.builder().welfareType(a.type()).build();
                row.setCreatedBy(actor.getUsername());
            }
            row.setAmount(money(a.amount()));
            touch(row, actor);
            amounts.save(row);
        }
        return listAmounts();
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(p -> new StaffOption(p.getId(), name(p), p.getStaffNumber()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        List<PendingAction> out = new ArrayList<>();
        if (authorities.contains("WELFARE_MANAGE")) {
            long submitted = requests.countByStatus(WelfareStatus.SUBMITTED);
            if (submitted > 0) out.add(PendingAction.queue("Welfare", "Welfare requests to decide", OFFICER_LINK, submitted));
            long toPay = requests.countByStatus(WelfareStatus.APPROVED);
            if (toPay > 0) out.add(PendingAction.queue("Welfare", "Approved welfare payments to record", OFFICER_LINK, toPay));
        }
        return out;
    }

    // ---- helpers ----

    private WelfareRequest create(StaffProfile p, RequestInput in, MultipartFile document, User by, boolean hr) {
        StoredDocument stored = document == null || document.isEmpty() ? null : storage.store(document, by);
        WelfareRequest r = WelfareRequest.builder().staffProfile(p).welfareType(in.type()).note(in.note().trim())
                .document(stored).raisedBy(by.getUsername()).raisedByHr(hr).build();
        r.setCreatedBy(by.getUsername());
        r.setUpdatedBy(by.getUsername());
        r.setCreatedAt(clock.instant());
        return requests.save(r);
    }

    private WelfareRequest decidable(Long id, User actor) {
        WelfareRequest r = find(id);
        if (r.getStatus() != WelfareStatus.SUBMITTED) throw new IllegalArgumentException("This request has already been decided");
        if (isOwner(r, actor)) throw new AccessDeniedException("Another welfare officer must decide on your own request");
        return r;
    }

    private BigDecimal standardAmount(WelfareType t) {
        if (t == WelfareType.OTHER) return null;
        return amounts.findByWelfareType(t).map(WelfareAmount::getAmount).orElse(null);
    }

    private WelfareRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Welfare request not found"));
    }

    private static boolean isOwner(WelfareRequest r, User user) {
        User owner = r.getStaffProfile().getUser();
        return owner != null && user != null && Objects.equals(owner.getId(), user.getId());
    }

    private void decide(WelfareRequest r, String note, User actor) {
        r.setDecidedBy(actor.getUsername());
        r.setDecidedAt(Instant.now(clock));
        r.setDecisionNote(note == null || note.isBlank() ? null : note.trim());
        touch(r, actor);
    }

    private void touch(com.uniservice.core.common.BaseEntity e, User actor) {
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(Instant.now(clock));
    }

    private void notify(WelfareRequest r, String message) {
        User u = r.getStaffProfile().getUser();
        if (u != null) notifications.notify(u, message, MY_LINK);
    }

    private void notifyOfficers(String message) {
        for (User u : users.findByRoles_NameAndEnabledTrue(OFFICER_ROLE)) notifications.notify(u, message, OFFICER_LINK);
    }

    private WelfareResponse toResponse(WelfareRequest r) {
        StaffProfile p = r.getStaffProfile();
        StoredDocument d = r.getDocument();
        return new WelfareResponse(r.getId(), p.getId(), name(p), p.getStaffNumber(), r.getWelfareType(), r.getWelfareType().label(),
                r.getNote(), d != null, d == null ? null : d.getOriginalFilename(), r.getRaisedBy(), r.isRaisedByHr(),
                r.getStatus(), r.getAmount(), standardAmount(r.getWelfareType()), r.getDecidedBy(), r.getDecidedAt(),
                r.getDecisionNote(), r.getPaidOn(), r.getPaymentReference(), r.getCreatedAt());
    }

    private static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    static String naira(BigDecimal amount) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.UK);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "₦" + f.format(amount);
    }
}
