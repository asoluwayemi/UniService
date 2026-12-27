package com.uniservice.cooperative.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.cooperative.dto.CooperativeDtos.*;
import com.uniservice.cooperative.entity.*;
import com.uniservice.cooperative.repository.*;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.loans.entity.RepaymentSource;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.loans.service.LoanService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Staff cooperative societies: joining, the savings statement, member requests (change of monthly savings,
 * withdrawals paid outside payroll) and cooperative loans guaranteed by fellow members. Deductions through payroll
 * live in {@link CooperativePayrollService}. Cooperative loans are kept apart from university staff loans.
 */
@Service
@RequiredArgsConstructor
public class CooperativeService {

    static final String OFFICER_ROLE = "HR_ADMIN";
    private static final String MY_LINK = "/my-cooperative";
    private static final String OFFICER_LINK = "/cooperative";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Set<MembershipStatus> OPEN = EnumSet.of(MembershipStatus.APPLIED, MembershipStatus.ACTIVE);
    private static final Set<CoopLoanStatus> UNDECIDED = EnumSet.of(CoopLoanStatus.AWAITING_GUARANTORS, CoopLoanStatus.PENDING_APPROVAL);

    private final CooperativeSocietyRepository societies;
    private final CooperativeMembershipRepository memberships;
    private final CooperativeRequestRepository requests;
    private final LedgerEntryRepository ledger;
    private final CooperativeLoanRepository loans;
    private final LoanGuarantorRepository guarantors;
    private final CoopLoanRepaymentRepository repayments;
    private final StandingDeductionRepository standingDeductions;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final CooperativePayrollService payroll;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyCooperative mine(User user) {
        List<SocietyResponse> open = societies.findAllByOrderByNameAsc().stream().filter(CooperativeSociety::isActive)
                .map(this::toResponse).toList();
        StaffProfile me = staffProfiles.findByUser(user).orElse(null);
        if (me == null) return new MyCooperative(open, List.of(), List.of());
        List<CooperativeMembership> mine = memberships.findByStaffProfileOrderByAppliedOnDescIdDesc(me);
        List<CooperativeMembership> active = mine.stream().filter(m -> m.getStatus() == MembershipStatus.ACTIVE).toList();
        List<GuaranteeAsk> asks = active.isEmpty() ? List.of()
                : guarantors.findByMembershipInAndStatus(active, GuarantorStatus.PENDING).stream()
                .filter(g -> g.getLoan().getStatus() == CoopLoanStatus.AWAITING_GUARANTORS)
                .map(g -> new GuaranteeAsk(g.getId(), g.getLoan().getId(), g.getLoan().getMembership().getSociety().getName(),
                        name(g.getLoan().getMembership().getStaffProfile()), g.getLoan().getPrincipal(), g.getLoan().getMonths(),
                        g.getLoan().getPurpose(), g.getCreatedAt()))
                .toList();
        return new MyCooperative(open, mine.stream().map(this::detail).toList(), asks);
    }

    @Transactional
    public MembershipResponse join(JoinRequest in, User user) {
        StaffProfile me = profileOf(user);
        if (!CooperativePayrollService.ON_PAYROLL.contains(me.getEmploymentStatus())) {
            throw new IllegalArgumentException("Only staff on the payroll can join a cooperative, because savings are deducted from salary");
        }
        CooperativeSociety s = society(in.societyId());
        if (!s.isActive()) throw new IllegalArgumentException(s.getName() + " is not taking new members");
        if (memberships.existsBySocietyAndStaffProfileAndStatusIn(s, me, OPEN)) {
            throw new IllegalArgumentException("You are already a member of " + s.getName() + " or have an application waiting");
        }
        BigDecimal amount = money(in.monthlyAmount());
        atLeastMinimum(s, amount);
        CooperativeMembership m = CooperativeMembership.builder().society(s).staffProfile(me).monthlyAmount(amount)
                .appliedOn(LocalDate.now(clock)).build();
        stamp(m, user);
        memberships.save(m);
        notifyOfficers(name(me) + " applied to join " + s.getName() + ", saving " + naira(amount) + " a month.");
        return toResponse(m);
    }

    @Transactional
    public MembershipResponse cancelApplication(Long membershipId, User user) {
        CooperativeMembership m = ownMembership(membershipId, user);
        if (m.getStatus() != MembershipStatus.APPLIED) throw new IllegalArgumentException("Only an application still waiting can be cancelled");
        m.setStatus(MembershipStatus.CANCELLED);
        touch(m, user);
        return toResponse(memberships.save(m));
    }

    @Transactional
    public RequestResponse changeAmount(Long membershipId, ChangeAmountRequest in, User user) {
        CooperativeMembership m = activeOwnMembership(membershipId, user);
        BigDecimal amount = money(in.monthlyAmount());
        atLeastMinimum(m.getSociety(), amount);
        BigDecimal next = payroll.monthlyAmountFor(m, YearMonth.now(clock).plusMonths(1));
        if (amount.compareTo(next) == 0) throw new IllegalArgumentException("You already save " + naira(amount) + " a month");
        if (!requests.findByMembershipAndKindAndStatus(m, RequestKind.CHANGE_AMOUNT, RequestStatus.PENDING).isEmpty()) {
            throw new IllegalArgumentException("You already asked to change your monthly savings. Cancel that request or wait for the decision.");
        }
        CooperativeRequest r = CooperativeRequest.builder().membership(m).kind(RequestKind.CHANGE_AMOUNT).amount(amount)
                .reason(blankToNull(in.reason())).build();
        stamp(r, user);
        requests.save(r);
        notifyOfficers(name(m.getStaffProfile()) + " asked to change their monthly savings in " + m.getSociety().getName()
                + " to " + naira(amount) + ".");
        return toResponse(r);
    }

    @Transactional
    public RequestResponse withdraw(Long membershipId, WithdrawalRequest in, User user) {
        CooperativeMembership m = activeOwnMembership(membershipId, user);
        BigDecimal amount = money(in.amount());
        BigDecimal allowed = withdrawable(m, null);
        if (amount.compareTo(allowed) > 0) {
            throw new IllegalArgumentException("You can withdraw at most " + naira(allowed) + " now. Savings that secure a "
                    + "cooperative loan and withdrawals already asked for are held back.");
        }
        CooperativeRequest r = CooperativeRequest.builder().membership(m).kind(RequestKind.WITHDRAWAL).amount(amount)
                .reason(in.reason().trim()).build();
        stamp(r, user);
        requests.save(r);
        notifyOfficers(name(m.getStaffProfile()) + " asked to withdraw " + naira(amount) + " from their savings in "
                + m.getSociety().getName() + ".");
        return toResponse(r);
    }

    @Transactional
    public RequestResponse cancelRequest(Long requestId, User user) {
        CooperativeRequest r = request(requestId);
        if (!isOwner(r.getMembership(), user)) throw new AccessDeniedException("Not your request");
        if (r.getStatus() != RequestStatus.PENDING) throw new IllegalArgumentException("Only a request still waiting for a decision can be cancelled");
        r.setStatus(RequestStatus.CANCELLED);
        touch(r, user);
        return toResponse(requests.save(r));
    }

    @Transactional
    public LoanResponse applyForLoan(Long membershipId, LoanApplication in, User user) {
        CooperativeMembership m = activeOwnMembership(membershipId, user);
        CooperativeSociety s = m.getSociety();
        if (!CooperativePayrollService.ON_PAYROLL.contains(m.getStaffProfile().getEmploymentStatus())) {
            throw new IllegalArgumentException("Only staff on the payroll can borrow, because repayments are deducted from salary");
        }
        if (!loans.findByMembershipAndStatusIn(m, UNDECIDED).isEmpty()) {
            throw new IllegalArgumentException("You already have a loan application in progress. Cancel it or wait for the outcome.");
        }
        if (in.months() > s.getMaxLoanMonths()) {
            throw new IllegalArgumentException(s.getName() + " loans must be repaid within " + months(s.getMaxLoanMonths()));
        }
        BigDecimal amount = money(in.amount());
        LoanLimit limit = loanLimit(m, null);
        if (limit.balance().signum() <= 0) throw new IllegalArgumentException("You need savings in " + s.getName() + " before you can borrow");
        if (amount.compareTo(limit.available()) > 0) {
            throw new IllegalArgumentException("You can borrow at most " + naira(limit.available()) + " now: "
                    + limit.multiple().stripTrailingZeros().toPlainString() + " times your savings of " + naira(limit.balance())
                    + (limit.outstanding().signum() > 0 ? ", less the " + naira(limit.outstanding()) + " you still owe" : "") + ".");
        }
        List<CooperativeMembership> named = guarantorMemberships(m, in.guarantorMembershipIds());
        BigDecimal total = money(amount.multiply(BigDecimal.ONE.add(s.getLoanInterestRate().divide(HUNDRED, 6, RoundingMode.HALF_UP))));
        CooperativeLoan loan = CooperativeLoan.builder().membership(m).principal(amount).interestRate(s.getLoanInterestRate())
                .totalRepayable(total).months(in.months()).installment(LoanService.installment(total, in.months()))
                .purpose(in.purpose().trim())
                .status(named.isEmpty() ? CoopLoanStatus.PENDING_APPROVAL : CoopLoanStatus.AWAITING_GUARANTORS).build();
        stamp(loan, user);
        loans.save(loan);
        for (CooperativeMembership g : named) {
            LoanGuarantor lg = LoanGuarantor.builder().loan(loan).membership(g).build();
            stamp(lg, user);
            guarantors.save(lg);
            notify(g, name(m.getStaffProfile()) + " named you as a guarantor for a " + naira(amount) + " loan from "
                    + s.getName() + ". Please confirm or decline.");
        }
        if (named.isEmpty()) notifyOfficers(name(m.getStaffProfile()) + " applied for a " + naira(amount) + " loan from " + s.getName() + ".");
        return toResponse(loan);
    }

    @Transactional
    public LoanResponse cancelLoan(Long loanId, User user) {
        CooperativeLoan loan = loan(loanId);
        if (!isOwner(loan.getMembership(), user)) throw new AccessDeniedException("Not your loan");
        if (!UNDECIDED.contains(loan.getStatus())) throw new IllegalArgumentException("Only an application still in progress can be cancelled");
        loan.setStatus(CoopLoanStatus.CANCELLED);
        touch(loan, user);
        return toResponse(loans.save(loan));
    }

    /** A guarantor confirms or declines. Once every guarantor confirms, the loan goes to the cooperative officer. */
    @Transactional
    public LoanResponse answerGuarantee(Long guarantorId, GuarantorAnswer in, User user) {
        LoanGuarantor g = guarantors.findById(guarantorId).orElseThrow(() -> new NoSuchElementException("Guarantee not found"));
        if (!isOwner(g.getMembership(), user)) throw new AccessDeniedException("This guarantee was not asked of you");
        CooperativeLoan loan = g.getLoan();
        if (g.getStatus() != GuarantorStatus.PENDING || loan.getStatus() != CoopLoanStatus.AWAITING_GUARANTORS) {
            throw new IllegalArgumentException("This guarantee has already been answered or the loan is no longer waiting for it");
        }
        g.setStatus(Boolean.TRUE.equals(in.accept()) ? GuarantorStatus.CONFIRMED : GuarantorStatus.DECLINED);
        g.setNote(blankToNull(in.note()));
        g.setRespondedAt(Instant.now(clock));
        touch(g, user);
        guarantors.save(g);
        String guarantor = name(g.getMembership().getStaffProfile());
        if (g.getStatus() == GuarantorStatus.DECLINED) {
            loan.setStatus(CoopLoanStatus.DECLINED);
            loan.setDecisionNote(guarantor + " declined to guarantee the loan");
            touch(loan, user);
            notify(loan.getMembership(), guarantor + " declined to guarantee your " + naira(loan.getPrincipal())
                    + " cooperative loan, so the application has closed. You can apply again with another guarantor.");
        } else if (guarantors.findByLoanOrderByIdAsc(loan).stream().allMatch(x -> x.getStatus() == GuarantorStatus.CONFIRMED)) {
            loan.setStatus(CoopLoanStatus.PENDING_APPROVAL);
            touch(loan, user);
            notify(loan.getMembership(), "Your guarantors have confirmed. Your " + naira(loan.getPrincipal())
                    + " cooperative loan is now with the cooperative officer.");
            notifyOfficers(name(loan.getMembership().getStaffProfile()) + " applied for a " + naira(loan.getPrincipal())
                    + " loan from " + loan.getMembership().getSociety().getName() + "; the guarantors have confirmed.");
        }
        return toResponse(loans.save(loan));
    }

    // ---- officer: societies ----

    @Transactional(readOnly = true)
    public List<SocietyResponse> listSocieties() {
        return societies.findAllByOrderByNameAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public SocietyResponse createSociety(SocietyRequest in, User actor) {
        if (societies.existsByNameIgnoreCase(in.name().trim())) throw new IllegalArgumentException("A society with this name already exists");
        CooperativeSociety s = new CooperativeSociety();
        apply(s, in);
        stamp(s, actor);
        return toResponse(societies.save(s));
    }

    @Transactional
    public SocietyResponse updateSociety(Long id, SocietyRequest in, User actor) {
        CooperativeSociety s = society(id);
        if (societies.existsByNameIgnoreCaseAndIdNot(in.name().trim(), id)) throw new IllegalArgumentException("A society with this name already exists");
        apply(s, in);
        touch(s, actor);
        return toResponse(societies.save(s));
    }

    // ---- officer: members ----

    @Transactional(readOnly = true)
    public List<MembershipResponse> listMembers() {
        return memberships.findByStatusInOrderByAppliedOnDescIdDesc(OPEN).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public MembershipDetail memberDetail(Long membershipId) {
        return detail(membership(membershipId));
    }

    @Transactional
    public MembershipResponse approveMembership(Long id, DecisionRequest in, User actor) {
        CooperativeMembership m = membership(id);
        if (m.getStatus() != MembershipStatus.APPLIED) throw new IllegalArgumentException("This application has already been decided");
        notOwn(m, actor, "Another cooperative officer must decide on your own application");
        YearMonth start = payroll.firstOpenPeriod(YearMonth.now(clock));
        m.setStatus(MembershipStatus.ACTIVE);
        m.setStartPeriod(start.toString());
        decide(m, in == null ? null : in.note(), actor);
        BigDecimal fee = m.getSociety().getEntranceFee();
        notify(m, "Welcome to " + m.getSociety().getName() + ". " + naira(m.getMonthlyAmount()) + " a month will be deducted from your pay from "
                + monthName(start) + (fee.signum() > 0 ? ", plus the entrance fee of " + naira(fee) + " once." : "."));
        return toResponse(memberships.save(m));
    }

    @Transactional
    public MembershipResponse declineMembership(Long id, DeclineRequest in, User actor) {
        CooperativeMembership m = membership(id);
        if (m.getStatus() != MembershipStatus.APPLIED) throw new IllegalArgumentException("This application has already been decided");
        notOwn(m, actor, "Another cooperative officer must decide on your own application");
        m.setStatus(MembershipStatus.DECLINED);
        decide(m, in.note(), actor);
        notify(m, "Your application to join " + m.getSociety().getName() + " was not approved: " + in.note().trim());
        return toResponse(memberships.save(m));
    }

    // ---- officer: requests ----

    @Transactional(readOnly = true)
    public List<RequestResponse> listRequests() {
        return requests.findAllByOrderByCreatedAtDescIdDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public RequestResponse approveRequest(Long id, DecisionRequest in, User actor) {
        CooperativeRequest r = pendingRequest(id, actor);
        CooperativeMembership m = r.getMembership();
        if (r.getKind() == RequestKind.CHANGE_AMOUNT) {
            YearMonth from = payroll.firstOpenPeriod(YearMonth.now(clock).plusMonths(1));
            r.setEffectivePeriod(from.toString());
            r.setStatus(RequestStatus.APPROVED);
            notify(m, "Your monthly savings in " + m.getSociety().getName() + " change to " + naira(r.getAmount())
                    + " from " + monthName(from) + ".");
        } else {
            BigDecimal allowed = withdrawable(m, r);
            if (r.getAmount().compareTo(allowed) > 0) {
                throw new IllegalArgumentException("Only " + naira(allowed) + " can be withdrawn now, so this request cannot be approved as it is");
            }
            r.setStatus(RequestStatus.APPROVED);
            notify(m, "Your withdrawal of " + naira(r.getAmount()) + " from " + m.getSociety().getName()
                    + " was approved. You will be told when it is paid.");
        }
        decide(r, in == null ? null : in.note(), actor);
        return toResponse(requests.save(r));
    }

    @Transactional
    public RequestResponse declineRequest(Long id, DeclineRequest in, User actor) {
        CooperativeRequest r = pendingRequest(id, actor);
        r.setStatus(RequestStatus.DECLINED);
        decide(r, in.note(), actor);
        notify(r.getMembership(), "Your request to " + (r.getKind() == RequestKind.WITHDRAWAL ? "withdraw " : "save ")
                + naira(r.getAmount()) + (r.getKind() == RequestKind.WITHDRAWAL ? "" : " a month") + " was not approved: " + in.note().trim());
        return toResponse(requests.save(r));
    }

    /** Records that an approved withdrawal was paid (outside payroll); it then comes off the savings balance. */
    @Transactional
    public RequestResponse recordPayment(Long id, PaymentRequest in, User actor) {
        CooperativeRequest r = request(id);
        if (r.getKind() != RequestKind.WITHDRAWAL || r.getStatus() != RequestStatus.APPROVED) {
            throw new IllegalArgumentException("Only an approved withdrawal can be marked as paid");
        }
        if (in.paidOn().isAfter(LocalDate.now(clock))) throw new IllegalArgumentException("The payment date cannot be in the future");
        r.setStatus(RequestStatus.PAID);
        r.setPaidOn(in.paidOn());
        r.setPaymentReference(in.reference().trim());
        r.setPaidBy(actor.getUsername());
        touch(r, actor);
        requests.save(r);
        LedgerEntry e = LedgerEntry.builder().membership(r.getMembership()).entryType(EntryType.WITHDRAWAL).entryDate(in.paidOn())
                .amount(r.getAmount()).requestId(r.getId()).note("Withdrawal, ref " + in.reference().trim()).build();
        e.setCreatedBy(actor.getUsername());
        ledger.save(e);
        notify(r.getMembership(), naira(r.getAmount()) + " from your savings in " + r.getMembership().getSociety().getName()
                + " has been paid to you (ref " + in.reference().trim() + ").");
        return toResponse(r);
    }

    // ---- officer: loans ----

    @Transactional(readOnly = true)
    public List<LoanResponse> listLoans() {
        return loans.findAllByOrderByCreatedAtDescIdDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public LoanResponse approveLoan(Long id, DecisionRequest in, User actor) {
        CooperativeLoan loan = loan(id);
        if (loan.getStatus() != CoopLoanStatus.PENDING_APPROVAL) {
            throw new IllegalArgumentException(loan.getStatus() == CoopLoanStatus.AWAITING_GUARANTORS
                    ? "The guarantors have not all confirmed yet" : "This loan has already been decided");
        }
        notOwn(loan.getMembership(), actor, "Another cooperative officer must decide on your own loan");
        LoanLimit limit = loanLimit(loan.getMembership(), loan);
        if (loan.getPrincipal().compareTo(limit.available()) > 0) {
            throw new IllegalArgumentException("The member can borrow at most " + naira(limit.available()) + " now, so this loan cannot be approved");
        }
        YearMonth start = payroll.firstOpenPeriod(YearMonth.now(clock).plusMonths(1));
        loan.setStartPeriod(start.toString());
        loan.setStatus(CoopLoanStatus.ACTIVE);
        decide(loan, in == null ? null : in.note(), actor);
        notify(loan.getMembership(), "Your " + naira(loan.getPrincipal()) + " loan from " + loan.getMembership().getSociety().getName()
                + " was approved. " + naira(loan.getInstallment()) + " a month will be deducted from your pay from " + monthName(start) + ".");
        return toResponse(loans.save(loan));
    }

    @Transactional
    public LoanResponse declineLoan(Long id, DeclineRequest in, User actor) {
        CooperativeLoan loan = loan(id);
        if (!UNDECIDED.contains(loan.getStatus())) throw new IllegalArgumentException("This loan has already been decided");
        notOwn(loan.getMembership(), actor, "Another cooperative officer must decide on your own loan");
        loan.setStatus(CoopLoanStatus.DECLINED);
        decide(loan, in.note(), actor);
        notify(loan.getMembership(), "Your " + naira(loan.getPrincipal()) + " cooperative loan was not approved: " + in.note().trim());
        return toResponse(loans.save(loan));
    }

    // ---- officer: contributions ----

    /** What finalized payroll deducted in one month, per member. Only recorded deductions are listed. */
    @Transactional(readOnly = true)
    public Contributions contributions(String period, Long societyId) {
        try {
            YearMonth.parse(period);
        } catch (java.time.DateTimeException e) {
            throw new IllegalArgumentException("The month must look like 2027-03");
        }
        Map<Long, BigDecimal[]> sums = new LinkedHashMap<>();
        Map<Long, CooperativeMembership> who = new HashMap<>();
        for (LedgerEntry e : ledger.findByPeriodOrderByIdAsc(period)) {
            if (e.getPayrollRunId() == null || e.getEntryType() == EntryType.WITHDRAWAL) continue;
            CooperativeMembership m = e.getMembership();
            who.put(m.getId(), m);
            BigDecimal[] s = sums.computeIfAbsent(m.getId(), k -> zeros());
            int i = e.getEntryType() == EntryType.SAVINGS ? 0 : 1;
            s[i] = s[i].add(e.getAmount());
        }
        for (CoopLoanRepayment r : repayments.findByPeriodOrderByIdAsc(period)) {
            if (r.getSource() != RepaymentSource.PAYROLL) continue;
            CooperativeMembership m = r.getLoan().getMembership();
            who.put(m.getId(), m);
            BigDecimal[] s = sums.computeIfAbsent(m.getId(), k -> zeros());
            s[2] = s[2].add(r.getAmount());
        }
        List<ContributionRow> rows = new ArrayList<>();
        BigDecimal ts = BigDecimal.ZERO, tf = BigDecimal.ZERO, tl = BigDecimal.ZERO;
        for (var en : sums.entrySet()) {
            CooperativeMembership m = who.get(en.getKey());
            if (societyId != null && !m.getSociety().getId().equals(societyId)) continue;
            BigDecimal[] s = en.getValue();
            rows.add(new ContributionRow(period, m.getId(), m.getSociety().getName(), m.getStaffProfile().getStaffNumber(),
                    name(m.getStaffProfile()), s[0], s[1], s[2], s[0].add(s[1]).add(s[2])));
            ts = ts.add(s[0]);
            tf = tf.add(s[1]);
            tl = tl.add(s[2]);
        }
        rows.sort(Comparator.comparing(ContributionRow::societyName).thenComparing(ContributionRow::staffNumber));
        return new Contributions(period, societyId, rows, ts, tf, tl, ts.add(tf).add(tl));
    }

    @Transactional(readOnly = true)
    public byte[] contributionsCsv(String period, Long societyId) {
        Contributions c = contributions(period, societyId);
        StringBuilder sb = new StringBuilder("Month,Society,Staff number,Name,Savings,Entrance fee,Loan repayment,Total\n");
        for (ContributionRow r : c.rows()) {
            sb.append(String.join(",", r.period(), csv(r.societyName()), csv(r.staffNumber()), csv(r.staffName()),
                    plain(r.savings()), plain(r.entranceFee()), plain(r.loanRepayment()), plain(r.total()))).append('\n');
        }
        sb.append(String.join(",", c.period(), "Total", "", "", plain(c.totalSavings()), plain(c.totalEntranceFees()),
                plain(c.totalLoanRepayments()), plain(c.total()))).append('\n');
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---- dashboard ----

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        List<PendingAction> out = new ArrayList<>();
        LocalDate today = LocalDate.now(clock);
        staffProfiles.findByUser(user).ifPresent(me -> {
            List<CooperativeMembership> active = memberships.findByStaffProfileAndStatus(me, MembershipStatus.ACTIVE);
            if (active.isEmpty()) return;
            guarantors.findByMembershipInAndStatus(active, GuarantorStatus.PENDING).stream()
                    .filter(g -> g.getLoan().getStatus() == CoopLoanStatus.AWAITING_GUARANTORS)
                    .forEach(g -> out.add(PendingAction.item("Cooperative",
                            "Confirm a loan guarantee for " + name(g.getLoan().getMembership().getStaffProfile()),
                            naira(g.getLoan().getPrincipal()) + " from " + g.getLoan().getMembership().getSociety().getName(),
                            MY_LINK, null, today)));
        });
        if (authorities.contains("COOPERATIVE_MANAGE")) {
            queue(out, "Cooperative applications to decide", memberships.countByStatus(MembershipStatus.APPLIED));
            queue(out, "Cooperative member requests to decide", requests.countByStatus(RequestStatus.PENDING));
            queue(out, "Cooperative loans to decide", loans.countByStatus(CoopLoanStatus.PENDING_APPROVAL));
            queue(out, "Cooperative withdrawals to pay", requests.countByKindAndStatus(RequestKind.WITHDRAWAL, RequestStatus.APPROVED));
        }
        return out;
    }

    private static void queue(List<PendingAction> out, String title, long count) {
        if (count > 0) out.add(PendingAction.queue("Cooperative", title, OFFICER_LINK, count));
    }

    // ---- rules ----

    /** What the member may still borrow: the society's multiple of their savings, less what they already owe. */
    LoanLimit loanLimit(CooperativeMembership m, CooperativeLoan except) {
        CooperativeSociety s = m.getSociety();
        BigDecimal balance = payroll.balance(m);
        BigDecimal owed = loans.findByMembershipAndStatusIn(m, List.of(CoopLoanStatus.ACTIVE)).stream()
                .filter(l -> except == null || !l.getId().equals(except.getId()))
                .map(payroll::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal available = money(balance.multiply(s.getLoanMultiple())).subtract(owed).max(BigDecimal.ZERO);
        return new LoanLimit(money(balance), s.getLoanMultiple(), money(owed), money(available), s.getMaxLoanMonths(),
                s.getLoanInterestRate(), s.getGuarantorsRequired());
    }

    /**
     * Savings that can be withdrawn: the balance, less withdrawals already asked for (leaving out {@code except}), less
     * the savings that secure what is still owed on cooperative loans.
     */
    BigDecimal withdrawable(CooperativeMembership m, CooperativeRequest except) {
        BigDecimal reserved = requests.findByMembershipAndKindAndStatusIn(m, RequestKind.WITHDRAWAL,
                        List.of(RequestStatus.PENDING, RequestStatus.APPROVED)).stream()
                .filter(r -> except == null || !Objects.equals(r.getId(), except.getId()))
                .map(CooperativeRequest::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal owed = loans.findByMembershipAndStatusIn(m, List.of(CoopLoanStatus.ACTIVE)).stream()
                .map(payroll::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal multiple = m.getSociety().getLoanMultiple();
        BigDecimal secured = owed.signum() == 0 ? BigDecimal.ZERO
                : multiple.signum() == 0 ? owed : owed.divide(multiple, 2, RoundingMode.UP);
        return money(payroll.balance(m).subtract(reserved).subtract(secured).max(BigDecimal.ZERO));
    }

    private List<CooperativeMembership> guarantorMemberships(CooperativeMembership borrower, List<Long> ids) {
        CooperativeSociety s = borrower.getSociety();
        Set<Long> distinct = new LinkedHashSet<>(ids);
        if (distinct.size() != ids.size()) throw new IllegalArgumentException("Name each guarantor only once");
        if (distinct.size() != s.getGuarantorsRequired()) {
            throw new IllegalArgumentException(s.getName() + " loans need " + s.getGuarantorsRequired()
                    + (s.getGuarantorsRequired() == 1 ? " guarantor" : " guarantors"));
        }
        List<CooperativeMembership> out = new ArrayList<>();
        for (Long id : distinct) {
            CooperativeMembership g = memberships.findById(id).orElseThrow(() -> new IllegalArgumentException("A guarantor was not found"));
            if (!g.getSociety().getId().equals(s.getId()) || g.getStatus() != MembershipStatus.ACTIVE) {
                throw new IllegalArgumentException(name(g.getStaffProfile()) + " is not a member of " + s.getName());
            }
            if (g.getStaffProfile().getId().equals(borrower.getStaffProfile().getId())) {
                throw new IllegalArgumentException("You cannot guarantee your own loan");
            }
            out.add(g);
        }
        return out;
    }

    private static void atLeastMinimum(CooperativeSociety s, BigDecimal amount) {
        if (amount.compareTo(s.getMonthlyMinimum()) < 0) {
            throw new IllegalArgumentException(s.getName() + " members save at least " + naira(s.getMonthlyMinimum()) + " a month");
        }
    }

    private CooperativeRequest pendingRequest(Long id, User actor) {
        CooperativeRequest r = request(id);
        if (r.getStatus() != RequestStatus.PENDING) throw new IllegalArgumentException("This request has already been decided");
        notOwn(r.getMembership(), actor, "Another cooperative officer must decide on your own request");
        return r;
    }

    private static void apply(CooperativeSociety s, SocietyRequest in) {
        s.setName(in.name().trim());
        s.setRegistrationNumber(blankToNull(in.registrationNumber()));
        s.setMonthlyMinimum(money(in.monthlyMinimum()));
        s.setEntranceFee(money(in.entranceFee()));
        s.setLoanMultiple(in.loanMultiple().setScale(2, RoundingMode.HALF_UP));
        s.setMaxLoanMonths(in.maxLoanMonths());
        s.setLoanInterestRate(in.loanInterestRate().setScale(2, RoundingMode.HALF_UP));
        s.setGuarantorsRequired(in.guarantorsRequired());
        s.setActive(in.active() == null || in.active());
    }

    // ---- views ----

    private MembershipDetail detail(CooperativeMembership m) {
        List<LedgerEntry> entries = ledger.findByMembershipOrderByEntryDateAscIdAsc(m);
        List<StatementLine> statement = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (LedgerEntry e : entries) {
            running = running.add(CooperativePayrollService.signed(e));
            statement.add(new StatementLine(e.getId(), e.getEntryDate(), e.getPeriod(), e.getEntryType(), describe(e), e.getAmount(), money(running)));
        }
        boolean active = m.getStatus() == MembershipStatus.ACTIVE;
        List<MemberOption> others = !active ? List.of() : memberships.findBySocietyAndStatus(m.getSociety(), MembershipStatus.ACTIVE).stream()
                .filter(o -> !o.getStaffProfile().getId().equals(m.getStaffProfile().getId()))
                .map(o -> new MemberOption(o.getId(), name(o.getStaffProfile()), o.getStaffProfile().getStaffNumber()))
                .sorted(Comparator.comparing(MemberOption::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
        return new MembershipDetail(toResponse(m), statement,
                loans.findByMembershipOrderByCreatedAtDescIdDesc(m).stream().map(this::toResponse).toList(),
                requests.findByMembershipOrderByCreatedAtDescIdDesc(m).stream().map(this::toResponse).toList(),
                active ? loanLimit(m, null) : null, active ? withdrawable(m, null) : BigDecimal.ZERO, others);
    }

    private static String describe(LedgerEntry e) {
        return switch (e.getEntryType()) {
            case SAVINGS -> "Monthly savings, " + monthName(YearMonth.parse(e.getPeriod()));
            case ENTRANCE_FEE -> "Entrance fee (not part of savings)";
            case WITHDRAWAL -> e.getNote() == null ? "Withdrawal" : e.getNote();
        };
    }

    private SocietyResponse toResponse(CooperativeSociety s) {
        long members = s.getId() == null ? 0 : memberships.findBySocietyAndStatus(s, MembershipStatus.ACTIVE).size();
        return new SocietyResponse(s.getId(), s.getName(), s.getRegistrationNumber(), s.getMonthlyMinimum(), s.getEntranceFee(),
                s.getLoanMultiple(), s.getMaxLoanMonths(), s.getLoanInterestRate(), s.getGuarantorsRequired(), s.isActive(), members);
    }

    MembershipResponse toResponse(CooperativeMembership m) {
        StaffProfile p = m.getStaffProfile();
        boolean active = m.getStatus() == MembershipStatus.ACTIVE;
        BigDecimal owed = !active ? BigDecimal.ZERO : loans.findByMembershipAndStatusIn(m, List.of(CoopLoanStatus.ACTIVE)).stream()
                .map(payroll::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MembershipResponse(m.getId(), m.getSociety().getId(), m.getSociety().getName(), p.getId(), name(p),
                p.getStaffNumber(), m.getStatus(), m.getMonthlyAmount(),
                active ? payroll.monthlyAmountFor(m, YearMonth.now(clock)) : m.getMonthlyAmount(), m.getAppliedOn(),
                m.getStartPeriod(), m.getId() == null ? BigDecimal.ZERO : money(payroll.balance(m)),
                m.getId() != null && ledger.existsByMembershipAndEntryType(m, EntryType.ENTRANCE_FEE), m.getSociety().getEntranceFee(),
                money(owed), m.getDecidedBy(), m.getDecidedAt(), m.getDecisionNote(), standingDeductionWarning(p));
    }

    /** University standing deductions entered by hand for cooperative savings would be deducted on top of these. */
    private String standingDeductionWarning(StaffProfile p) {
        YearMonth now = YearMonth.now(clock);
        return standingDeductions.findByStaffProfileOrderByStartPeriodDesc(p).stream()
                .filter(d -> d.getEndPeriod() == null || !YearMonth.parse(d.getEndPeriod()).isBefore(now))
                .filter(d -> d.getName() != null && d.getName().toLowerCase(Locale.ROOT).contains("cooperative"))
                .findFirst()
                .map(d -> "A standing deduction \"" + d.getName() + "\" of " + naira(d.getMonthlyAmount())
                        + " a month is also set up in Loans & deductions. Stop it there so savings are not deducted twice.")
                .orElse(null);
    }

    private RequestResponse toResponse(CooperativeRequest r) {
        CooperativeMembership m = r.getMembership();
        StaffProfile p = m.getStaffProfile();
        return new RequestResponse(r.getId(), m.getId(), m.getSociety().getName(), p.getId(), name(p), p.getStaffNumber(),
                r.getKind(), r.getAmount(), r.getReason(), r.getStatus(), r.getEffectivePeriod(), r.getDecidedBy(),
                r.getDecidedAt(), r.getDecisionNote(), r.getPaidOn(), r.getPaymentReference(), r.getCreatedAt());
    }

    LoanResponse toResponse(CooperativeLoan l) {
        CooperativeMembership m = l.getMembership();
        StaffProfile p = m.getStaffProfile();
        List<CoopLoanRepayment> paid = l.getId() == null ? List.of() : repayments.findByLoanOrderByPaidOnAscIdAsc(l);
        BigDecimal repaid = paid.stream().map(CoopLoanRepayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean running = l.getStatus() == CoopLoanStatus.ACTIVE || l.getStatus() == CoopLoanStatus.COMPLETED;
        BigDecimal outstanding = running ? l.getTotalRepayable().subtract(repaid).max(BigDecimal.ZERO) : BigDecimal.ZERO;
        List<GuarantorResponse> gs = l.getId() == null ? List.of() : guarantors.findByLoanOrderByIdAsc(l).stream()
                .map(g -> new GuarantorResponse(g.getId(), g.getMembership().getId(), name(g.getMembership().getStaffProfile()),
                        g.getMembership().getStaffProfile().getStaffNumber(), g.getStatus(), g.getRespondedAt(), g.getNote()))
                .toList();
        return new LoanResponse(l.getId(), m.getId(), m.getSociety().getName(), p.getId(), name(p), p.getStaffNumber(),
                l.getStatus(), l.getPrincipal(), l.getInterestRate(), l.getTotalRepayable(), l.getMonths(), l.getInstallment(),
                l.getStartPeriod(), l.getPurpose(), money(repaid), money(outstanding), l.getDecidedBy(), l.getDecidedAt(),
                l.getDecisionNote(), l.getCreatedAt(), gs, schedule(l, paid),
                paid.stream().map(r -> new RepaymentResponse(r.getId(), r.getAmount(), r.getSource(), r.getPeriod(), r.getPaidOn(), r.getNote())).toList());
    }

    /**
     * Months already repaid, then the months still to come: equal installments from the next month after the last
     * repayment (or the start month), the last one smaller if needed. Before approval it shows the planned months.
     */
    List<ScheduleLine> schedule(CooperativeLoan l, List<CoopLoanRepayment> paid) {
        if (l.getStatus() == CoopLoanStatus.DECLINED || l.getStatus() == CoopLoanStatus.CANCELLED) return List.of();
        List<ScheduleLine> out = new ArrayList<>();
        BigDecimal repaid = BigDecimal.ZERO;
        YearMonth last = null;
        for (CoopLoanRepayment r : paid) {
            out.add(new ScheduleLine(r.getPeriod() != null ? r.getPeriod() : YearMonth.from(r.getPaidOn()).toString(), r.getAmount(), r.getAmount(), true));
            repaid = repaid.add(r.getAmount());
            YearMonth p = r.getPeriod() != null ? YearMonth.parse(r.getPeriod()) : YearMonth.from(r.getPaidOn());
            if (last == null || p.isAfter(last)) last = p;
        }
        BigDecimal left = l.getTotalRepayable().subtract(repaid);
        YearMonth next = l.getStartPeriod() != null ? YearMonth.parse(l.getStartPeriod()) : YearMonth.now(clock).plusMonths(1);
        if (last != null && !last.isBefore(next)) next = last.plusMonths(1);
        while (left.signum() > 0) {
            BigDecimal amount = l.getInstallment().min(left);
            out.add(new ScheduleLine(next.toString(), amount, BigDecimal.ZERO, false));
            left = left.subtract(amount);
            next = next.plusMonths(1);
        }
        return out;
    }

    // ---- helpers ----

    private StaffProfile profileOf(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new IllegalArgumentException("You have no staff profile"));
    }

    private CooperativeSociety society(Long id) {
        return societies.findById(id).orElseThrow(() -> new NoSuchElementException("Cooperative society not found"));
    }

    private CooperativeMembership membership(Long id) {
        return memberships.findById(id).orElseThrow(() -> new NoSuchElementException("Membership not found"));
    }

    private CooperativeRequest request(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Request not found"));
    }

    private CooperativeLoan loan(Long id) {
        return loans.findById(id).orElseThrow(() -> new NoSuchElementException("Cooperative loan not found"));
    }

    private CooperativeMembership ownMembership(Long id, User user) {
        CooperativeMembership m = membership(id);
        if (!isOwner(m, user)) throw new AccessDeniedException("Not your membership");
        return m;
    }

    private CooperativeMembership activeOwnMembership(Long id, User user) {
        CooperativeMembership m = ownMembership(id, user);
        if (m.getStatus() != MembershipStatus.ACTIVE) throw new IllegalArgumentException("You are not an active member of " + m.getSociety().getName());
        return m;
    }

    private static boolean isOwner(CooperativeMembership m, User user) {
        User owner = m.getStaffProfile().getUser();
        return owner != null && user != null && Objects.equals(owner.getId(), user.getId());
    }

    private static void notOwn(CooperativeMembership m, User actor, String message) {
        if (isOwner(m, actor)) throw new AccessDeniedException(message);
    }

    private void notify(CooperativeMembership m, String message) {
        User u = m.getStaffProfile().getUser();
        if (u != null) notifications.notify(u, message, MY_LINK);
    }

    private void notifyOfficers(String message) {
        for (User u : users.findByRoles_NameAndEnabledTrue(OFFICER_ROLE)) notifications.notify(u, message, OFFICER_LINK);
    }

    private void stamp(com.uniservice.core.common.BaseEntity e, User user) {
        e.setCreatedBy(user.getUsername());
        e.setUpdatedBy(user.getUsername());
    }

    private void touch(com.uniservice.core.common.BaseEntity e, User user) {
        e.setUpdatedBy(user.getUsername());
        e.setUpdatedAt(Instant.now(clock));
    }

    private void decide(CooperativeMembership m, String note, User actor) {
        m.setDecidedBy(actor.getUsername());
        m.setDecidedAt(Instant.now(clock));
        m.setDecisionNote(blankToNull(note));
        touch(m, actor);
    }

    private void decide(CooperativeRequest r, String note, User actor) {
        r.setDecidedBy(actor.getUsername());
        r.setDecidedAt(Instant.now(clock));
        r.setDecisionNote(blankToNull(note));
        touch(r, actor);
    }

    private void decide(CooperativeLoan l, String note, User actor) {
        l.setDecidedBy(actor.getUsername());
        l.setDecidedAt(Instant.now(clock));
        l.setDecisionNote(blankToNull(note));
        touch(l, actor);
    }

    static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static String plain(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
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

    private static String months(int n) {
        return n + (n == 1 ? " month" : " months");
    }

    static String monthName(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL, Locale.UK) + " " + ym.getYear();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
