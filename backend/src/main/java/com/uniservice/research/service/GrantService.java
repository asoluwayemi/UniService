package com.uniservice.research.service;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.research.dto.ResearchDtos.*;
import com.uniservice.research.entity.*;
import com.uniservice.research.repository.ResearchGrantRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;

/**
 * Research grants and projects: staff record them with their investigators, the research office sets reporting dates
 * on awarded grants, and the principal investigator files the interim and final reports.
 */
@Service
@RequiredArgsConstructor
public class GrantService {

    public static final String MANAGE = "RESEARCH_MANAGE";
    /** Reports show in "Waiting for you" this many days before they are due. */
    static final int REPORT_NOTICE_DAYS = 30;
    static final String MY_RESEARCH = "/my-research";

    private final ResearchGrantRepository grants;
    private final StaffProfileRepository staffProfiles;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final PublicationService publications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public List<GrantView> mine(User user) {
        StaffProfile me = profileFor(user);
        return grants.findInvolving(me).stream()
                .sorted(Comparator.comparing(GrantService::sortDate, Comparator.reverseOrder()).thenComparing(ResearchGrant::getId, Comparator.reverseOrder()))
                .map(g -> view(g, me, false)).toList();
    }

    @Transactional
    public GrantView create(User user, GrantInput in) {
        StaffProfile me = profileFor(user);
        ResearchGrant g = ResearchGrant.builder().recordedBy(me).build();
        apply(g, in, me);
        return view(grants.save(g), me, false);
    }

    /** The colleague who recorded the grant or its staff principal investigator may change it. */
    @Transactional
    public GrantView update(Long id, User user, GrantInput in) {
        StaffProfile me = profileFor(user);
        ResearchGrant g = find(id);
        if (!canEdit(g, me)) throw new AccessDeniedException("Only the colleague who recorded this grant or its principal investigator can change it");
        apply(g, in, me);
        return view(grants.save(g), me, false);
    }

    @Transactional
    public void delete(Long id, User user) {
        StaffProfile me = profileFor(user);
        ResearchGrant g = find(id);
        if (!PublicationService.same(g.getRecordedBy(), me)) throw new AccessDeniedException("Only the colleague who recorded this grant can delete it");
        if (g.getReports().stream().anyMatch(GrantReport::isSubmitted)) {
            throw new IllegalArgumentException("Reports have been filed on this grant, so it cannot be deleted. Mark it completed instead");
        }
        grants.delete(g);
    }

    @Transactional
    public GrantView submitReport(Long grantId, Long reportId, User user, String summary, MultipartFile file) {
        StaffProfile me = profileFor(user);
        ResearchGrant g = find(grantId);
        if (!PublicationService.same(g.reportingLead(), me)) {
            throw new AccessDeniedException("Reports are filed by the grant's principal investigator");
        }
        GrantReport r = report(g, reportId);
        if (r.isSubmitted()) throw new IllegalArgumentException("This report has already been filed");
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Attach the report document");
        r.setDocument(storage.store(file, user));
        r.setSummary(summary == null || summary.isBlank() ? null : limit(summary.strip(), 4000));
        r.setSubmittedAt(clock.instant());
        grants.save(g);
        return view(g, me, false);
    }

    @Transactional(readOnly = true)
    public StoredDocument reportFile(Long grantId, Long reportId, User user, boolean office) {
        ResearchGrant g = find(grantId);
        if (!office) {
            StaffProfile me = profileFor(user);
            if (!involved(g, me)) throw new AccessDeniedException("You are not on this grant");
        }
        GrantReport r = report(g, reportId);
        if (r.getDocument() == null) throw new NoSuchElementException("No document was filed with this report");
        return r.getDocument();
    }

    // ---- research office ----

    @Transactional(readOnly = true)
    public List<GrantView> all() {
        return grants.findAll().stream()
                .sorted(Comparator.comparing(GrantService::sortDate, Comparator.reverseOrder()).thenComparing(ResearchGrant::getId, Comparator.reverseOrder()))
                .map(g -> view(g, null, true)).toList();
    }

    @Transactional
    public GrantView addReportDate(Long grantId, ReportDateInput in) {
        ResearchGrant g = find(grantId);
        if (!g.isFunded()) throw new IllegalArgumentException("Reporting dates are set on awarded grants only");
        if (in.kind() == GrantReportKind.FINAL && g.getReports().stream().anyMatch(r -> r.getKind() == GrantReportKind.FINAL)) {
            throw new IllegalArgumentException("This grant already has a final report date");
        }
        g.getReports().add(GrantReport.builder().grant(g).kind(in.kind()).dueDate(in.dueDate()).build());
        grants.save(g);
        StaffProfile lead = g.reportingLead();
        if (lead.getUser() != null) {
            notifications.notify(lead.getUser(), "The research office asked for the " + label(in.kind()) + " report on \""
                    + g.getTitle() + "\" by " + in.dueDate(), MY_RESEARCH);
        }
        return view(g, null, true);
    }

    @Transactional
    public GrantView removeReportDate(Long grantId, Long reportId) {
        ResearchGrant g = find(grantId);
        GrantReport r = report(g, reportId);
        if (r.isSubmitted()) throw new IllegalArgumentException("This report has been filed and cannot be removed");
        g.getReports().remove(r);
        grants.save(g);
        return view(g, null, true);
    }

    /** Totals of funded grants (awarded, ongoing, completed) in naira at each grant's recorded rate. */
    @Transactional(readOnly = true)
    public GrantTotals totals(Integer year) {
        List<ResearchGrant> funded = grants.findAll().stream()
                .filter(ResearchGrant::isFunded)
                .filter(g -> year == null || year.equals(year(g)))
                .toList();
        BigDecimal total = funded.stream().map(ResearchGrant::amountInNaira).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, List<ResearchGrant>> byCurrency = new TreeMap<>();
        funded.forEach(g -> byCurrency.computeIfAbsent(g.getCurrency(), k -> new ArrayList<>()).add(g));
        List<CurrencyTotal> currencies = byCurrency.entrySet().stream().map(e -> new CurrencyTotal(e.getKey(), e.getValue().size(),
                e.getValue().stream().map(ResearchGrant::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                e.getValue().stream().map(ResearchGrant::amountInNaira).reduce(BigDecimal.ZERO, BigDecimal::add))).toList();
        return new GrantTotals(year, funded.size(), total,
                group(funded, ResearchGrant::getFunder),
                group(funded, g -> g.getFunderType().name()),
                group(funded, g -> PublicationService.department(g.reportingLead())),
                group(funded, g -> String.valueOf(year(g))),
                currencies);
    }

    @Transactional(readOnly = true)
    public String csv() {
        List<List<?>> rows = new ArrayList<>();
        rows.add(List.of("Title", "Funder", "Funder type", "Status", "Amount", "Currency", "Rate to NGN", "Amount (NGN)",
                "Start", "End", "Principal investigator", "Co-investigators", "Department", "Reports due", "Reports filed"));
        for (GrantView v : all()) {
            rows.add(Arrays.asList(v.title(), v.funder(), v.funderType(), v.status(), v.amount(), v.currency(), v.rateToNaira(),
                    v.amountNaira(), v.startDate(), v.endDate(), v.piName(),
                    String.join("; ", v.investigators().stream().filter(i -> i.role() == InvestigatorRole.CO_INVESTIGATOR).map(InvestigatorView::name).toList()),
                    v.department(), v.reports().stream().filter(r -> !"SUBMITTED".equals(r.state())).count(),
                    v.reports().stream().filter(r -> "SUBMITTED".equals(r.state())).count()));
        }
        return ResearchCsv.write(rows);
    }

    // ---- "Waiting for you" ----

    /** Reports due within {@value #REPORT_NOTICE_DAYS} days or overdue for the PI; queues for the research office. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = LocalDate.now(clock);
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).ifPresent(me -> grants.findInvolving(me).stream()
                .filter(ResearchGrant::isFunded)
                .filter(g -> PublicationService.same(g.reportingLead(), me))
                .forEach(g -> g.getReports().stream()
                        .filter(r -> !r.isSubmitted() && !r.getDueDate().isAfter(today.plusDays(REPORT_NOTICE_DAYS)))
                        .forEach(r -> out.add(PendingAction.item("Research",
                                "File the " + label(r.getKind()) + " report: " + g.getTitle(),
                                (r.getDueDate().isBefore(today) ? "Overdue since " : "Due on ") + r.getDueDate() + " for " + g.getFunder(),
                                MY_RESEARCH, r.getDueDate(), today)))));
        if (authorities.contains(MANAGE)) {
            long toVerify = publications.countAwaitingVerification();
            if (toVerify > 0) out.add(PendingAction.queue("Research", "Publications to verify", "/research/manage", toVerify));
            long overdue = grants.findByStatusIn(List.of(GrantStatus.AWARDED, GrantStatus.ONGOING, GrantStatus.COMPLETED)).stream()
                    .flatMap(g -> g.getReports().stream())
                    .filter(r -> !r.isSubmitted() && r.getDueDate().isBefore(today)).count();
            if (overdue > 0) out.add(PendingAction.queue("Research", "Overdue grant reports", "/research/manage", overdue));
        }
        return out;
    }

    // ---- helpers ----

    private void apply(ResearchGrant g, GrantInput in, StaffProfile me) {
        if (in.amount().signum() <= 0) throw new IllegalArgumentException("The amount must be more than zero");
        String currency = in.currency().strip().toUpperCase(Locale.ROOT);
        if (!currency.matches("[A-Z]{3}")) throw new IllegalArgumentException("Use a three-letter currency code such as NGN or USD");
        BigDecimal rate = currency.equals("NGN") ? BigDecimal.ONE : in.rateToNaira();
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException("Enter the exchange rate to naira used for this grant");
        }
        if (in.startDate() != null && in.endDate() != null && in.endDate().isBefore(in.startDate())) {
            throw new IllegalArgumentException("The end date is before the start date");
        }
        g.setTitle(limit(in.title().strip(), 300));
        g.setFunder(limit(in.funder().strip(), 200));
        g.setFunderType(in.funderType());
        g.setAmount(in.amount().setScale(2, java.math.RoundingMode.HALF_UP));
        g.setCurrency(currency);
        g.setRateToNaira(rate);
        g.setStartDate(in.startDate());
        g.setEndDate(in.endDate());
        g.setStatus(in.status());
        g.setDescription(in.description() == null || in.description().isBlank() ? null : limit(in.description().strip(), 2000));

        // Who is on it: the person saving with their role, a staff PI when they are a co-investigator, then co-investigators.
        Map<Long, InvestigatorRole> wanted = new LinkedHashMap<>();
        Map<Long, StaffProfile> people = new HashMap<>();
        wanted.put(me.getId(), in.myRole());
        people.put(me.getId(), me);
        if (in.myRole() == InvestigatorRole.CO_INVESTIGATOR && in.piStaffProfileId() != null && !in.piStaffProfileId().equals(me.getId())) {
            wanted.put(in.piStaffProfileId(), InvestigatorRole.PRINCIPAL_INVESTIGATOR);
        }
        if (in.coInvestigatorIds() != null) in.coInvestigatorIds().stream().filter(Objects::nonNull)
                .forEach(id -> wanted.putIfAbsent(id, InvestigatorRole.CO_INVESTIGATOR));
        boolean staffPi = wanted.containsValue(InvestigatorRole.PRINCIPAL_INVESTIGATOR);
        g.setExternalPiName(staffPi || in.externalPiName() == null || in.externalPiName().isBlank() ? null : limit(in.externalPiName().strip(), 200));

        // Update in place: removing and re-adding the same person would break the unique key at flush.
        g.getInvestigators().removeIf(i -> !wanted.containsKey(i.getStaffProfile().getId()));
        for (GrantInvestigator i : g.getInvestigators()) i.setRole(wanted.get(i.getStaffProfile().getId()));
        Set<Long> present = new HashSet<>();
        g.getInvestigators().forEach(i -> present.add(i.getStaffProfile().getId()));
        wanted.forEach((id, role) -> {
            if (present.contains(id)) return;
            StaffProfile s = people.containsKey(id) ? people.get(id) : staffProfiles.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Staff member " + id + " was not found"));
            g.getInvestigators().add(GrantInvestigator.builder().grant(g).staffProfile(s).role(role).build());
        });
    }

    GrantView view(ResearchGrant g, StaffProfile viewer, boolean office) {
        LocalDate today = LocalDate.now(clock);
        String pi = g.staffPi().map(PublicationService::name).orElse(g.getExternalPiName());
        List<InvestigatorView> inv = g.getInvestigators().stream()
                .sorted(Comparator.comparing((GrantInvestigator i) -> i.getRole() != InvestigatorRole.PRINCIPAL_INVESTIGATOR)
                        .thenComparing(i -> PublicationService.name(i.getStaffProfile())))
                .map(i -> new InvestigatorView(i.getStaffProfile().getId(), PublicationService.name(i.getStaffProfile()), i.getRole())).toList();
        List<ReportView> reports = g.getReports().stream()
                .sorted(Comparator.comparing(GrantReport::getDueDate))
                .map(r -> new ReportView(r.getId(), r.getKind(), r.getDueDate(), state(r, today), r.getSubmittedAt(), r.getSummary(), r.getDocument() != null))
                .toList();
        return new GrantView(g.getId(), g.getTitle(), g.getFunder(), g.getFunderType(), g.getAmount(), g.getCurrency(), g.getRateToNaira(),
                g.amountInNaira(), g.getStartDate(), g.getEndDate(), g.getStatus(), pi, g.getExternalPiName(), g.getDescription(),
                g.getRecordedBy().getId(), PublicationService.name(g.getRecordedBy()), PublicationService.department(g.reportingLead()),
                inv, reports, viewer != null && canEdit(g, viewer), viewer != null && PublicationService.same(g.reportingLead(), viewer),
                viewer == null ? null : g.getInvestigators().stream().filter(i -> PublicationService.same(i.getStaffProfile(), viewer))
                        .map(GrantInvestigator::getRole).findFirst().orElse(null));
    }

    static String state(GrantReport r, LocalDate today) {
        if (r.isSubmitted()) return "SUBMITTED";
        if (r.getDueDate().isBefore(today)) return "OVERDUE";
        if (!r.getDueDate().isAfter(today.plusDays(REPORT_NOTICE_DAYS))) return "DUE";
        return "UPCOMING";
    }

    private static List<TotalRow> group(List<ResearchGrant> list, Function<ResearchGrant, String> key) {
        Map<String, List<ResearchGrant>> m = new TreeMap<>();
        list.forEach(g -> m.computeIfAbsent(key.apply(g), k -> new ArrayList<>()).add(g));
        return m.entrySet().stream()
                .map(e -> new TotalRow(e.getKey(), e.getValue().size(),
                        e.getValue().stream().map(ResearchGrant::amountInNaira).reduce(BigDecimal.ZERO, BigDecimal::add)))
                .sorted(Comparator.comparing(TotalRow::naira).reversed().thenComparing(TotalRow::key))
                .toList();
    }

    /** The grant's year: its start date, or when it was recorded. */
    static int year(ResearchGrant g) {
        if (g.getStartDate() != null) return g.getStartDate().getYear();
        return g.getCreatedAt() == null ? LocalDate.now().getYear() : g.getCreatedAt().atZone(ZoneId.systemDefault()).getYear();
    }

    private static LocalDate sortDate(ResearchGrant g) {
        return g.getStartDate() != null ? g.getStartDate() : LocalDate.of(year(g), 1, 1);
    }

    private static boolean canEdit(ResearchGrant g, StaffProfile me) {
        return PublicationService.same(g.getRecordedBy(), me) || g.staffPi().map(p -> PublicationService.same(p, me)).orElse(false);
    }

    private static boolean involved(ResearchGrant g, StaffProfile me) {
        return PublicationService.same(g.getRecordedBy(), me)
                || g.getInvestigators().stream().anyMatch(i -> PublicationService.same(i.getStaffProfile(), me));
    }

    private static GrantReport report(ResearchGrant g, Long reportId) {
        return g.getReports().stream().filter(r -> Objects.equals(r.getId(), reportId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Report not found"));
    }

    private static String label(GrantReportKind k) {
        return k == GrantReportKind.FINAL ? "final" : "interim";
    }

    private ResearchGrant find(Long id) {
        return grants.findById(id).orElseThrow(() -> new NoSuchElementException("Grant not found"));
    }

    private StaffProfile profileFor(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("No staff profile exists for this account yet"));
    }

    private static String limit(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
