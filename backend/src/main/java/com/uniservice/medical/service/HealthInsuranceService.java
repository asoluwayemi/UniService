package com.uniservice.medical.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.medical.dto.HealthInsuranceDtos.*;
import com.uniservice.medical.dto.MedicalDtos.DependantInput;
import com.uniservice.medical.entity.*;
import com.uniservice.medical.repository.*;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Health insurance (NHIS/HMO) enrolment on top of the medical module's enrolment record. HR keeps the schemes and the
 * accredited providers; staff enrol themselves and their dependants within the scheme's limit and choose a primary
 * provider; changes of provider wait for HR. HR records each person's card number once it is issued. Nothing here
 * carries clinical detail.
 */
@Service
@RequiredArgsConstructor
public class HealthInsuranceService {

    static final String HR_ROLE = "HR_ADMIN";
    static final String HR_LINK = "/health-insurance";
    static final String STAFF_LINK = "/my-health";
    static final String NO_SCHEME = "Recorded by hand (no scheme)";
    static final String NO_PROVIDER = "No provider chosen";

    private final HealthSchemeRepository schemes;
    private final HealthProviderRepository providers;
    private final HealthInsuranceEnrolmentRepository enrolments;
    private final ProviderChangeRequestRepository providerChanges;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final HealthInsurancePayroll payroll;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyInsurance mine(User user) {
        StaffProfile me = myProfile(user);
        LocalDate today = today();
        BigDecimal basic = payroll.monthlyBasic(me);
        Optional<HealthInsuranceEnrolment> current = enrolments.findByStaffProfile(me).filter(e -> isCurrent(e, today));
        List<SchemeOption> options = current.isPresent() ? List.of() : schemes.findAllByOrderByNameAsc().stream()
                .filter(s -> s.openOn(today)).map(s -> option(s, basic)).toList();
        LocalDate changeFrom = current.map(this::providerChangeFrom).orElse(null);
        boolean canChange = current.map(e -> e.getHealthScheme() != null
                && !providerChanges.existsByEnrolmentAndStatus(e, ProviderChangeStatus.PENDING)
                && (providerChangeFrom(e) == null || !providerChangeFrom(e).isAfter(today))).orElse(false);
        List<ProviderOption> myProviders = current.map(HealthInsuranceEnrolment::getHealthScheme)
                .map(s -> option(s, basic).providers()).orElse(List.of());
        return new MyInsurance(current.map(this::view).orElse(null), options,
                providerChanges.findByStaffProfileOrderByCreatedAtDesc(me).stream().map(HealthInsuranceService::toResponse).toList(),
                myProviders, canChange,changeFrom != null && changeFrom.isAfter(today) ? changeFrom : null);
    }

    @Transactional
    public EnrolmentView enrol(User user, Enrol req) {
        StaffProfile me = myProfile(user);
        HealthInsuranceEnrolment e = enrolOn(me, scheme(req.schemeId()), provider(req.providerId()), today(),
                req.dependants() == null ? List.of() : req.dependants(), true);
        tellHr(MedicalService.displayName(user) + " enrolled on " + e.getHealthScheme().getName() + "; card numbers to record");
        return view(e);
    }

    @Transactional
    public ProviderChangeResponse requestProviderChange(User user, ProviderChangeInput req) {
        StaffProfile me = myProfile(user);
        LocalDate today = today();
        HealthInsuranceEnrolment e = enrolments.findByStaffProfile(me).filter(x -> isCurrent(x, today))
                .orElseThrow(() -> new IllegalArgumentException("You are not enrolled on a health insurance scheme"));
        HealthScheme scheme = e.getHealthScheme();
        if (scheme == null) throw new IllegalArgumentException("Your enrolment was recorded by HR; ask HR to change your provider");
        HealthProvider to = provider(req.providerId());
        if (e.getPrimaryProvider() != null && e.getPrimaryProvider().getId().equals(to.getId())) {
            throw new IllegalArgumentException("That is already your provider");
        }
        if (!scheme.accredits(to)) throw new IllegalArgumentException(to.getName() + " is not accredited under " + scheme.getName());
        if (providerChanges.existsByEnrolmentAndStatus(e, ProviderChangeStatus.PENDING)) {
            throw new IllegalArgumentException("You already have a provider change waiting for HR");
        }
        LocalDate from = providerChangeFrom(e);
        if (from != null && from.isAfter(today)) {
            throw new IllegalArgumentException(scheme.getName() + " allows a change of provider every " + scheme.getProviderChangeMonths()
                    + " months; you can ask from " + from);
        }
        ProviderChangeRequest r = providerChanges.save(ProviderChangeRequest.builder().enrolment(e).staffProfile(me)
                .fromProvider(e.getPrimaryProvider()).toProvider(to).reason(req.reason().trim()).build());
        tellHr(MedicalService.displayName(user) + " asked to change health-insurance provider to " + to.getName());
        return toResponse(r);
    }

    @Transactional
    public ProviderChangeResponse cancelProviderChange(User user, Long id) {
        ProviderChangeRequest r = providerChange(id);
        if (!r.getStaffProfile().getId().equals(myProfile(user).getId())) throw new AccessDeniedException("This request is not yours");
        if (r.getStatus() != ProviderChangeStatus.PENDING) throw new IllegalArgumentException("This request has already been dealt with");
        r.setStatus(ProviderChangeStatus.CANCELLED);
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(MedicalService.displayName(user));
        return toResponse(r);
    }

    // ---- HR: schemes and providers ----

    @Transactional(readOnly = true)
    public List<SchemeResponse> schemes() {
        Map<Long, Long> members = countBy(e -> e.getHealthScheme() == null ? null : e.getHealthScheme().getId());
        LocalDate today = today();
        return schemes.findAllByOrderByNameAsc().stream().map(s -> toResponse(s, today, members.getOrDefault(s.getId(), 0L))).toList();
    }

    @Transactional
    public SchemeResponse saveScheme(Long id, SaveScheme req) {
        String name = req.name().trim();
        HealthScheme s = id == null ? new HealthScheme() : scheme(id);
        if ((id == null || !s.getName().equalsIgnoreCase(name)) && schemes.existsByNameIgnoreCase(name)) {
            throw new IllegalArgumentException("A scheme called " + name + " already exists");
        }
        if (req.effectiveTo() != null && req.effectiveTo().isBefore(req.effectiveFrom())) {
            throw new IllegalArgumentException("The scheme must not end before it starts");
        }
        if (req.schemeType() == InsuranceScheme.HMO && blankToNull(req.hmoName()) == null) {
            throw new IllegalArgumentException("Give the name of the HMO");
        }
        if (req.premiumBasis() == PremiumBasis.PERCENT_OF_BASIC && req.premiumValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("A premium cannot be more than 100% of basic pay");
        }
        s.setName(name);
        s.setSchemeType(req.schemeType());
        s.setHmoName(blankToNull(req.hmoName()));
        s.setPlan(blankToNull(req.plan()));
        s.setDescription(blankToNull(req.description()));
        s.setPremiumBasis(req.premiumBasis());
        s.setPremiumValue(req.premiumValue());
        s.setEmployeeSharePercent(req.employeeSharePercent());
        s.setMaxSpouses(req.maxSpouses());
        s.setMaxChildren(req.maxChildren());
        s.setMaxChildAge(req.maxChildAge());
        s.setMaxOtherDependants(req.maxOtherDependants());
        s.setProviderChangeMonths(req.providerChangeMonths());
        s.setEffectiveFrom(req.effectiveFrom());
        s.setEffectiveTo(req.effectiveTo());
        s.setActive(req.active());
        if (s.getProviders() == null) s.setProviders(new HashSet<>());
        s.getProviders().clear();
        if (req.providerIds() != null) {
            for (Long pid : new LinkedHashSet<>(req.providerIds())) s.getProviders().add(provider(pid));
        }
        s.setUpdatedAt(clock.instant());
        HealthScheme saved = schemes.save(s);
        return toResponse(saved, today(), countBy(e -> e.getHealthScheme() == null ? null : e.getHealthScheme().getId())
                .getOrDefault(saved.getId(), 0L));
    }

    @Transactional(readOnly = true)
    public List<ProviderResponse> providers() {
        Map<Long, List<Long>> schemeIds = new HashMap<>();
        for (HealthScheme s : schemes.findAll()) {
            for (HealthProvider p : s.getProviders()) schemeIds.computeIfAbsent(p.getId(), k -> new ArrayList<>()).add(s.getId());
        }
        Map<Long, Long> members = countBy(e -> e.getPrimaryProvider() == null ? null : e.getPrimaryProvider().getId());
        return providers.findAllByOrderByNameAsc().stream()
                .map(p -> toResponse(p, schemeIds.getOrDefault(p.getId(), List.of()), members.getOrDefault(p.getId(), 0L))).toList();
    }

    @Transactional
    public ProviderResponse saveProvider(Long id, SaveProvider req) {
        HealthProvider p = id == null ? new HealthProvider() : provider(id);
        p.setName(req.name().trim());
        p.setProviderType(req.providerType());
        p.setAddress(blankToNull(req.address()));
        p.setCity(blankToNull(req.city()));
        p.setPhone(blankToNull(req.phone()));
        p.setAccreditationCode(blankToNull(req.accreditationCode()));
        p.setActive(req.active());
        p.setUpdatedAt(clock.instant());
        HealthProvider saved = providers.save(p);
        return toResponse(saved, List.of(), 0);
    }

    // ---- HR: enrolments ----

    @Transactional(readOnly = true)
    public List<EnrolmentView> enrolments() {
        LocalDate today = today();
        YearMonth month = YearMonth.from(today);
        return enrolments.findAllNewestFirst().stream().map(e -> view(e, month))
                .sorted(Comparator.comparing(EnrolmentView::active).reversed()
                        .thenComparing(EnrolmentView::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public EnrolmentView adminEnrol(AdminEnrol req, User user) {
        StaffProfile staff = staffProfiles.findById(req.staffProfileId())
                .orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        LocalDate start = req.startDate() == null ? today() : req.startDate();
        HealthInsuranceEnrolment e = enrolOn(staff, scheme(req.schemeId()), provider(req.providerId()), start,
                req.dependants(), false);
        tellOwner(staff, "HR enrolled you on " + e.getHealthScheme().getName());
        return view(e);
    }

    @Transactional
    public EnrolmentView recordCards(Long enrolmentId, RecordCards req) {
        HealthInsuranceEnrolment e = enrolment(enrolmentId);
        boolean hadAll = !e.awaitingCards();
        if (req.membershipNumber() != null) e.setMembershipNumber(blankToNull(req.membershipNumber()));
        if (req.dependants() != null) {
            Map<Long, InsuranceDependant> byId = e.getDependants().stream().collect(Collectors.toMap(InsuranceDependant::getId, d -> d));
            for (DependantCard c : req.dependants()) {
                InsuranceDependant d = byId.get(c.id());
                if (d == null) throw new IllegalArgumentException("Dependant " + c.id() + " is not on this enrolment");
                d.setCardNumber(blankToNull(c.cardNumber()));
            }
        }
        e.setUpdatedAt(clock.instant());
        HealthInsuranceEnrolment saved = enrolments.save(e);
        if (!hadAll && !saved.awaitingCards()) {
            tellOwner(saved.getStaffProfile(), "Your health insurance card numbers are ready to view");
        }
        return view(saved);
    }

    @Transactional
    public EnrolmentView endEnrolment(Long enrolmentId, EndEnrolment req) {
        HealthInsuranceEnrolment e = enrolment(enrolmentId);
        if (req.endDate().isBefore(e.getStartDate())) throw new IllegalArgumentException("The cover cannot end before it started");
        e.setEndDate(req.endDate());
        e.setUpdatedAt(clock.instant());
        for (ProviderChangeRequest r : providerChanges.findByStaffProfileOrderByCreatedAtDesc(e.getStaffProfile())) {
            if (r.getStatus() == ProviderChangeStatus.PENDING) {
                r.setStatus(ProviderChangeStatus.CANCELLED);
                r.setDecisionComment("Cover ended");
                r.setDecidedAt(clock.instant());
            }
        }
        tellOwner(e.getStaffProfile(), "Your health insurance cover ends on " + req.endDate());
        return view(enrolments.save(e));
    }

    @Transactional(readOnly = true)
    public List<ProviderChangeResponse> pendingProviderChanges() {
        return providerChanges.findByStatusOrderByCreatedAtAsc(ProviderChangeStatus.PENDING).stream()
                .map(HealthInsuranceService::toResponse).toList();
    }

    @Transactional
    public ProviderChangeResponse decideProviderChange(Long id, boolean approve, String comment, User user) {
        ProviderChangeRequest r = providerChange(id);
        if (r.getStatus() != ProviderChangeStatus.PENDING) throw new IllegalArgumentException("This request has already been dealt with");
        String note = blankToNull(comment);
        if (!approve && note == null) throw new IllegalArgumentException("Say why the request is declined");
        HealthInsuranceEnrolment e = r.getEnrolment();
        if (approve) {
            if (!isCurrent(e, today())) throw new IllegalArgumentException("This member's cover has ended");
            if (e.getHealthScheme() == null || !e.getHealthScheme().accredits(r.getToProvider())) {
                throw new IllegalArgumentException(r.getToProvider().getName() + " is no longer accredited under the member's scheme");
            }
            e.setPrimaryProvider(r.getToProvider());
            e.setProviderSince(today());
            e.setUpdatedAt(clock.instant());
            enrolments.save(e);
        }
        r.setStatus(approve ? ProviderChangeStatus.APPROVED : ProviderChangeStatus.DECLINED);
        r.setDecisionComment(note);
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(MedicalService.displayName(user));
        tellOwner(r.getStaffProfile(), "Your request to change health-insurance provider to " + r.getToProvider().getName()
                + " was " + (approve ? "approved" : "declined"));
        return toResponse(r);
    }

    // ---- reports ----

    @Transactional(readOnly = true)
    public Summary summary() {
        LocalDate today = today();
        List<StaffProfile> onPayroll = onPayroll();
        Set<Long> onPayrollIds = onPayroll.stream().map(StaffProfile::getId).collect(Collectors.toSet());
        List<HealthInsuranceEnrolment> current = enrolments.findAllNewestFirst().stream()
                .filter(e -> isCurrent(e, today) && onPayrollIds.contains(e.getStaffProfile().getId())).toList();
        return new Summary(onPayroll.size(), current.size(), onPayroll.size() - current.size(),
                current.stream().filter(HealthInsuranceEnrolment::awaitingCards).count(),
                providerChanges.countByStatus(ProviderChangeStatus.PENDING),
                conflicts(YearMonth.from(today)).size(),
                group(current, e -> e.getHealthScheme() == null ? null : e.getHealthScheme().getId(),
                        e -> e.getHealthScheme() == null ? NO_SCHEME : e.getHealthScheme().getName()),
                group(current, e -> e.getPrimaryProvider() == null ? null : e.getPrimaryProvider().getId(),
                        e -> e.getPrimaryProvider() == null ? NO_PROVIDER : e.getPrimaryProvider().getName()));
    }

    @Transactional(readOnly = true)
    public List<NotEnrolled> notEnrolled() {
        LocalDate today = today();
        Set<Long> enrolled = enrolments.findAllNewestFirst().stream().filter(e -> isCurrent(e, today))
                .map(e -> e.getStaffProfile().getId()).collect(Collectors.toSet());
        return onPayroll().stream().filter(s -> !enrolled.contains(s.getId()))
                .map(s -> new NotEnrolled(s.getId(), MedicalService.staffName(s), s.getStaffNumber(), unitName(s)))
                .sorted(Comparator.comparing(NotEnrolled::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Every member's premium for the month and the totals per scheme, as payroll will work them out. */
    @Transactional(readOnly = true)
    public PremiumSchedule premiumSchedule(String period, Long schemeId) {
        YearMonth month = parsePeriod(period);
        List<PremiumLine> lines = new ArrayList<>();
        for (HealthInsurancePayroll.Charge c : charges(month)) {
            if (schemeId != null && !schemeId.equals(c.scheme().getId())) continue;
            StaffProfile s = c.enrolment().getStaffProfile();
            lines.add(new PremiumLine(c.scheme().getId(), c.scheme().getName(), c.scheme().getHmoName(), s.getId(),
                    s.getStaffNumber(), MedicalService.staffName(s), c.enrolment().getDependants().size(), c.basic(),
                    c.premium(), c.employeeShare(), c.employerShare(), c.deducted()));
        }
        lines.sort(Comparator.comparing(PremiumLine::schemeName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(PremiumLine::staffNumber, Comparator.nullsLast(Comparator.naturalOrder())));
        Map<Long, List<PremiumLine>> byScheme = lines.stream()
                .collect(Collectors.groupingBy(PremiumLine::schemeId, LinkedHashMap::new, Collectors.toList()));
        List<SchemeTotal> totals = byScheme.values().stream().map(ls -> new SchemeTotal(ls.get(0).schemeId(),
                ls.get(0).schemeName(), ls.get(0).hmoName(), ls.size(), ls.stream().mapToLong(l -> 1 + l.dependants()).sum(),
                sum(ls, PremiumLine::premium), sum(ls, PremiumLine::employeeShare), sum(ls, PremiumLine::employerShare))).toList();
        return new PremiumSchedule(month.toString(), lines, totals);
    }

    @Transactional(readOnly = true)
    public byte[] premiumScheduleCsv(String period, Long schemeId) {
        PremiumSchedule schedule = premiumSchedule(period, schemeId);
        StringBuilder sb = new StringBuilder("Period,Scheme,HMO,Staff number,Staff name,Dependants,Monthly basic,Premium,"
                + "Staff share,University share,Deducted through payroll\n");
        for (PremiumLine l : schedule.lines()) {
            sb.append(String.join(",", schedule.period(), csv(l.schemeName()), csv(l.hmoName()), csv(l.staffNumber()),
                    csv(l.staffName()), String.valueOf(l.dependants()), plain(l.basic()), plain(l.premium()),
                    plain(l.employeeShare()), plain(l.employerShare()), l.deducted() ? "Yes" : "No (manual deduction)")).append('\n');
        }
        for (SchemeTotal t : schedule.totals()) {
            sb.append(String.join(",", schedule.period(), csv(t.schemeName()), csv(t.hmoName()), "", csv("Total (" + t.members()
                    + " members, " + t.lives() + " lives)"), "", "", plain(t.premium()), plain(t.employeeShare()),
                    plain(t.employerShare()), "")).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Members who also have a manual health deduction, so payroll leaves the scheme deduction out for them. */
    @Transactional(readOnly = true)
    public List<DeductionConflict> conflicts(YearMonth month) {
        return charges(month).stream().filter(c -> !c.deducted()).map(c -> {
            StaffProfile s = c.enrolment().getStaffProfile();
            return new DeductionConflict(c.enrolment().getId(), s.getId(), MedicalService.staffName(s), s.getStaffNumber(),
                    c.scheme().getName(), c.manualDeductions());
        }).sorted(Comparator.comparing(DeductionConflict::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional(readOnly = true)
    public List<DeductionConflict> currentConflicts() { return conflicts(YearMonth.from(today())); }

    // ---- dashboard counts ----

    public long countPendingProviderChanges() { return providerChanges.countByStatus(ProviderChangeStatus.PENDING); }

    @Transactional(readOnly = true)
    public long countAwaitingCards() {
        LocalDate today = today();
        return enrolments.findAllNewestFirst().stream().filter(e -> isCurrent(e, today) && e.getHealthScheme() != null)
                .filter(HealthInsuranceEnrolment::awaitingCards).count();
    }

    @Transactional(readOnly = true)
    public long countDeductionConflicts() { return currentConflicts().size(); }

    // ---- enrolment ----

    private HealthInsuranceEnrolment enrolOn(StaffProfile staff, HealthScheme scheme, HealthProvider provider, LocalDate start,
                                             List<DependantInput> dependants, boolean self) {
        LocalDate today = today();
        if (!scheme.openOn(today)) throw new IllegalArgumentException(scheme.getName() + " is not open for enrolment");
        if (start.isBefore(scheme.getEffectiveFrom())) throw new IllegalArgumentException("The cover cannot start before the scheme does");
        if (!scheme.accredits(provider)) throw new IllegalArgumentException(provider.getName() + " is not accredited under " + scheme.getName());
        Optional<HealthInsuranceEnrolment> existing = enrolments.findByStaffProfile(staff);
        // HR may move someone recorded by hand onto a scheme; otherwise a current enrolment blocks a new one.
        boolean convert = existing.isPresent() && isCurrent(existing.get(), today) && existing.get().getHealthScheme() == null && !self;
        if (existing.isPresent() && isCurrent(existing.get(), today) && !convert) {
            throw new IllegalArgumentException(self ? "You are already enrolled on health insurance" : "This member is already enrolled");
        }
        HealthInsuranceEnrolment e = existing.orElseGet(() -> HealthInsuranceEnrolment.builder().staffProfile(staff).build());
        List<DependantInput> people = dependants;
        if (people == null) {
            people = convert ? e.getDependants().stream()
                    .map(d -> new DependantInput(d.getFullName(), d.getRelationship(), d.getDateOfBirth())).toList() : List.of();
        }
        for (DependantInput d : people) {
            if (d.dateOfBirth() != null && d.dateOfBirth().isAfter(today)) {
                throw new IllegalArgumentException("A date of birth cannot be in the future");
            }
        }
        scheme.checkDependants(people.stream().map(d -> new HealthScheme.Person(d.relationship(), d.dateOfBirth())).toList(), today);
        e.setScheme(scheme.getSchemeType());
        e.setHmoName(scheme.getHmoName());
        e.setPlan(scheme.getPlan());
        e.setHealthScheme(scheme);
        e.setPrimaryProvider(provider);
        e.setProviderSince(start);
        e.setSelfEnrolled(self);
        e.setEndDate(null);
        if (!convert) {
            e.setMembershipNumber(null);
            e.setStartDate(start);
        }
        if (!convert || dependants != null) {
            e.getDependants().clear();
            for (DependantInput d : people) {
                e.getDependants().add(InsuranceDependant.builder().enrolment(e).fullName(d.fullName().trim())
                        .relationship(d.relationship()).dateOfBirth(d.dateOfBirth()).build());
            }
        }
        e.setUpdatedAt(clock.instant());
        return enrolments.save(e);
    }

    /** The first day the member may ask to change provider, or null if the scheme has no waiting period. */
    private LocalDate providerChangeFrom(HealthInsuranceEnrolment e) {
        if (e.getHealthScheme() == null || e.getHealthScheme().getProviderChangeMonths() == 0) return null;
        LocalDate since = e.getProviderSince() == null ? e.getStartDate() : e.getProviderSince();
        return since.plusMonths(e.getHealthScheme().getProviderChangeMonths());
    }

    private List<HealthInsurancePayroll.Charge> charges(YearMonth month) {
        List<HealthInsurancePayroll.Charge> out = new ArrayList<>();
        for (HealthInsuranceEnrolment e : enrolments.findAllNewestFirst()) {
            StaffProfile s = e.getStaffProfile();
            if (e.getHealthScheme() == null || !HealthInsurancePayroll.ON_PAYROLL.contains(s.getEmploymentStatus())) continue;
            payroll.charge(e, month, payroll.monthlyBasic(s)).ifPresent(out::add);
        }
        return out;
    }

    // ---- shaping ----

    private EnrolmentView view(HealthInsuranceEnrolment e) { return view(e, YearMonth.from(today())); }

    private EnrolmentView view(HealthInsuranceEnrolment e, YearMonth month) {
        StaffProfile s = e.getStaffProfile();
        HealthScheme scheme = e.getHealthScheme();
        BigDecimal premium = null, employee = null, employer = null;
        List<String> manual = List.of();
        if (scheme != null) {
            BigDecimal basic = payroll.monthlyBasic(s);
            premium = scheme.monthlyPremium(basic);
            employee = scheme.employeeShare(basic);
            employer = scheme.employerShare(basic);
            if (isCurrent(e, today())) manual = payroll.manualDeductions(s, month);
        }
        HealthProvider p = e.getPrimaryProvider();
        return new EnrolmentView(e.getId(), s.getId(), MedicalService.staffName(s), s.getStaffNumber(), unitName(s),
                scheme == null ? null : scheme.getId(), scheme == null ? null : scheme.getName(), e.getScheme(), e.getHmoName(),
                e.getPlan(), p == null ? null : p.getId(), p == null ? null : p.getName(), e.getProviderSince(),
                e.getMembershipNumber(), e.getStartDate(), e.getEndDate(), isCurrent(e, today()), e.isSelfEnrolled(),
                e.awaitingCards(), e.getDependants().stream().map(d -> new DependantView(d.getId(), d.getFullName(),
                        d.getRelationship(), d.getDateOfBirth(), d.getCardNumber())).toList(),
                premium, employee, employer, manual);
    }

    private static SchemeOption option(HealthScheme s, BigDecimal basic) {
        return new SchemeOption(s.getId(), s.getName(), s.getSchemeType(), s.getHmoName(), s.getPlan(), s.getDescription(),
                s.getPremiumBasis(), s.getPremiumValue(), s.getEmployeeSharePercent(), s.monthlyPremium(basic),
                s.employeeShare(basic), s.getMaxSpouses(), s.getMaxChildren(), s.getMaxChildAge(), s.getMaxOtherDependants(),
                s.getProviderChangeMonths(), s.getProviders().stream().filter(HealthProvider::isActive)
                .sorted(Comparator.comparing(HealthProvider::getName, String.CASE_INSENSITIVE_ORDER))
                .map(p -> new ProviderOption(p.getId(), p.getName(), p.getProviderType(), p.getAddress(), p.getCity())).toList());
    }

    private static SchemeResponse toResponse(HealthScheme s, LocalDate today, long members) {
        return new SchemeResponse(s.getId(), s.getName(), s.getSchemeType(), s.getHmoName(), s.getPlan(), s.getDescription(),
                s.getPremiumBasis(), s.getPremiumValue(), s.getEmployeeSharePercent(), s.getMaxSpouses(), s.getMaxChildren(),
                s.getMaxChildAge(), s.getMaxOtherDependants(), s.getProviderChangeMonths(), s.getEffectiveFrom(),
                s.getEffectiveTo(), s.isActive(), s.openOn(today),
                s.getProviders().stream().map(HealthProvider::getId).sorted().toList(), members);
    }

    private static ProviderResponse toResponse(HealthProvider p, List<Long> schemeIds, long members) {
        return new ProviderResponse(p.getId(), p.getName(), p.getProviderType(), p.getAddress(), p.getCity(), p.getPhone(),
                p.getAccreditationCode(), p.isActive(), schemeIds, members);
    }

    static ProviderChangeResponse toResponse(ProviderChangeRequest r) {
        StaffProfile s = r.getStaffProfile();
        HealthScheme scheme = r.getEnrolment().getHealthScheme();
        return new ProviderChangeResponse(r.getId(), r.getEnrolment().getId(), s.getId(), MedicalService.staffName(s),
                s.getStaffNumber(), scheme == null ? null : scheme.getName(),
                r.getFromProvider() == null ? null : r.getFromProvider().getName(), r.getToProvider().getId(),
                r.getToProvider().getName(), r.getReason(), r.getStatus(), r.getDecisionComment(), r.getCreatedAt(),
                r.getDecidedAt());
    }

    private List<GroupCount> group(List<HealthInsuranceEnrolment> list, Function<HealthInsuranceEnrolment, Long> id,
                                   Function<HealthInsuranceEnrolment, String> name) {
        Map<String, long[]> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Long> ids = new HashMap<>();
        for (HealthInsuranceEnrolment e : list) {
            long[] c = counts.computeIfAbsent(name.apply(e), k -> new long[2]);
            c[0]++;
            c[1] += e.getDependants().size();
            ids.put(name.apply(e), id.apply(e));
        }
        return counts.entrySet().stream().map(en -> new GroupCount(ids.get(en.getKey()), en.getKey(), en.getValue()[0], en.getValue()[1]))
                .sorted(Comparator.comparingLong(GroupCount::members).reversed()).toList();
    }

    /** Current members per key, for the counts on the scheme and provider lists. */
    private Map<Long, Long> countBy(Function<HealthInsuranceEnrolment, Long> key) {
        LocalDate today = today();
        Map<Long, Long> out = new HashMap<>();
        for (HealthInsuranceEnrolment e : enrolments.findAllNewestFirst()) {
            Long k = key.apply(e);
            if (k != null && isCurrent(e, today)) out.merge(k, 1L, Long::sum);
        }
        return out;
    }

    // ---- helpers ----

    private static boolean isCurrent(HealthInsuranceEnrolment e, LocalDate today) {
        return e.getEndDate() == null || !e.getEndDate().isBefore(today);
    }

    private List<StaffProfile> onPayroll() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(s -> HealthInsurancePayroll.ON_PAYROLL.contains(s.getEmploymentStatus())).toList();
    }

    private void tellHr(String message) {
        for (User u : users.findByRoles_NameAndEnabledTrue(HR_ROLE)) notifications.notify(u, message, HR_LINK);
    }

    private void tellOwner(StaffProfile staff, String message) {
        if (staff.getUser() != null) notifications.notify(staff.getUser(), message, STAFF_LINK);
    }

    private static YearMonth parsePeriod(String period) {
        try {
            return YearMonth.parse(period);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Give the month as yyyy-MM");
        }
    }

    private static BigDecimal sum(List<PremiumLine> lines, Function<PremiumLine, BigDecimal> f) {
        return lines.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static String plain(BigDecimal v) { return v == null ? "" : v.setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    private static String unitName(StaffProfile s) { return s.getOrgUnit() == null ? null : s.getOrgUnit().getName(); }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private HealthScheme scheme(Long id) {
        return schemes.findById(id).orElseThrow(() -> new NoSuchElementException("Scheme not found"));
    }

    private HealthProvider provider(Long id) {
        return providers.findById(id).orElseThrow(() -> new NoSuchElementException("Provider not found"));
    }

    private HealthInsuranceEnrolment enrolment(Long id) {
        return enrolments.findById(id).orElseThrow(() -> new NoSuchElementException("Enrolment not found"));
    }

    private ProviderChangeRequest providerChange(Long id) {
        return providerChanges.findById(id).orElseThrow(() -> new NoSuchElementException("Request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
