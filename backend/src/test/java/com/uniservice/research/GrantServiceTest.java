package com.uniservice.research;

import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.research.dto.ResearchDtos.*;
import com.uniservice.research.entity.*;
import com.uniservice.research.repository.ResearchGrantRepository;
import com.uniservice.research.service.GrantService;
import com.uniservice.research.service.PublicationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GrantServiceTest {

    @Mock private ResearchGrantRepository grants;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;
    @Mock private PublicationService publications;

    private GrantService service;
    private final List<ResearchGrant> saved = new ArrayList<>();
    private long reportIds = 700;
    private User adaUser, tundeUser, chikaUser;
    private StaffProfile ada, tunde, chika;

    @BeforeEach
    void setUp() {
        service = new GrantService(grants, staffProfiles, storage, notifications, publications,
                Clock.fixed(Instant.parse("2026-12-26T09:00:00Z"), ZoneOffset.UTC));
        OrgUnit physics = unit(101L, "Physics");
        OrgUnit chemistry = unit(102L, "Chemistry");
        adaUser = user(1L, "Ada", "Obi");
        tundeUser = user(2L, "Tunde", "Bello");
        chikaUser = user(3L, "Chika", "Eze");
        ada = staff(10L, adaUser, physics);
        tunde = staff(11L, tundeUser, chemistry);
        chika = staff(12L, chikaUser, physics);
        for (StaffProfile s : List.of(ada, tunde, chika)) {
            lenient().when(staffProfiles.findById(s.getId())).thenReturn(Optional.of(s));
            lenient().when(staffProfiles.findByUser(s.getUser())).thenReturn(Optional.of(s));
        }
        lenient().when(grants.save(any())).thenAnswer(inv -> {
            ResearchGrant g = inv.getArgument(0);
            if (g.getId() == null) { g.setId(300L + saved.size()); saved.add(g); }
            g.getReports().forEach(r -> { if (r.getId() == null) r.setId(reportIds++); });
            return g;
        });
        lenient().when(grants.findById(anyLong())).thenAnswer(inv -> saved.stream().filter(g -> g.getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(grants.findAll()).thenAnswer(inv -> List.copyOf(saved));
        lenient().when(grants.findInvolving(any())).thenAnswer(inv -> {
            StaffProfile s = inv.getArgument(0);
            return saved.stream().filter(g -> g.getRecordedBy().getId().equals(s.getId())
                    || g.getInvestigators().stream().anyMatch(i -> i.getStaffProfile().getId().equals(s.getId()))).toList();
        });
        lenient().when(grants.findByStatusIn(anyCollection())).thenAnswer(inv -> {
            Collection<GrantStatus> st = inv.getArgument(0);
            return saved.stream().filter(g -> st.contains(g.getStatus())).toList();
        });
    }

    // ---- recording ----

    @Test
    void recordsInvestigatorsWithOnePrincipalInvestigator() {
        GrantView v = service.create(tundeUser, grant("Cassava drying", GrantStatus.AWARDED, "USD", "50000", "1500",
                InvestigatorRole.CO_INVESTIGATOR, 10L, List.of(12L, 10L, 11L)));
        assertThat(v.piName()).isEqualTo("Ada Obi");
        assertThat(v.investigators()).extracting(i -> i.name() + ":" + i.role())
                .containsExactly("Ada Obi:PRINCIPAL_INVESTIGATOR", "Chika Eze:CO_INVESTIGATOR", "Tunde Bello:CO_INVESTIGATOR");
        assertThat(v.amountNaira()).isEqualByComparingTo("75000000.00");
        assertThat(v.department()).isEqualTo("Physics"); // the PI's department

        // Co-investigators see it on their list; the PI may change it, a co-investigator who did not record it may not.
        assertThat(service.mine(chikaUser)).hasSize(1);
        assertThat(service.mine(adaUser).get(0).canEdit()).isTrue();
        assertThatThrownBy(() -> service.update(v.id(), chikaUser, grant("x", GrantStatus.AWARDED, "NGN", "1", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()))).isInstanceOf(AccessDeniedException.class);

        // Editing keeps existing people in place and drops those no longer listed.
        GrantView edited = service.update(v.id(), adaUser, grant("Cassava drying", GrantStatus.ONGOING, "USD", "50000", "1500",
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of(11L)));
        assertThat(edited.investigators()).extracting(InvestigatorView::name).containsExactly("Ada Obi", "Tunde Bello");
    }

    @Test
    void naira_needs_no_rate_but_other_currencies_do() {
        GrantView v = service.create(adaUser, grant("Local", GrantStatus.APPLIED, "ngn", "2000000", "999",
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()));
        assertThat(v.currency()).isEqualTo("NGN");
        assertThat(v.rateToNaira()).isEqualByComparingTo("1");
        assertThatThrownBy(() -> service.create(adaUser, grant("Abroad", GrantStatus.APPLIED, "EUR", "100", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()))).hasMessageContaining("exchange rate");
    }

    // ---- reports ----

    @Test
    void reportDatesAreOnlyForAwardedGrants() {
        GrantView applied = service.create(adaUser, grant("Pending", GrantStatus.APPLIED, "NGN", "100", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()));
        assertThatThrownBy(() -> service.addReportDate(applied.id(), new ReportDateInput(GrantReportKind.INTERIM, LocalDate.of(2027, 1, 1))))
                .hasMessageContaining("awarded");
    }

    @Test
    void dueAndOverdueReportsWaitForThePrincipalInvestigator() {
        GrantView g = service.create(tundeUser, grant("Cassava drying", GrantStatus.AWARDED, "NGN", "1000000", null,
                InvestigatorRole.CO_INVESTIGATOR, 10L, List.of()));
        service.addReportDate(g.id(), new ReportDateInput(GrantReportKind.INTERIM, LocalDate.of(2026, 12, 1)));   // overdue
        service.addReportDate(g.id(), new ReportDateInput(GrantReportKind.INTERIM, LocalDate.of(2027, 1, 20)));   // due within 30 days
        GrantView withFinal = service.addReportDate(g.id(), new ReportDateInput(GrantReportKind.FINAL, LocalDate.of(2027, 6, 30))); // later
        verify(notifications, times(3)).notify(eq(adaUser), contains("Cassava drying"), eq("/my-research"));
        assertThat(withFinal.reports()).extracting(ReportView::state).containsExactly("OVERDUE", "DUE", "UPCOMING");
        assertThatThrownBy(() -> service.addReportDate(g.id(), new ReportDateInput(GrantReportKind.FINAL, LocalDate.of(2027, 7, 1))))
                .hasMessageContaining("final");

        List<PendingAction> forPi = service.pendingActions(adaUser, Set.of());
        assertThat(forPi).extracting(PendingAction::title).containsExactly(
                "File the interim report: Cassava drying", "File the interim report: Cassava drying");
        assertThat(forPi).extracting(PendingAction::overdue).containsExactly(true, false);
        assertThat(forPi.get(0).detail()).startsWith("Overdue since 2026-12-01");
        assertThat(forPi.get(0).link()).isEqualTo("/my-research");
        // The co-investigator who recorded it is not asked: the staff PI files the reports.
        assertThat(service.pendingActions(tundeUser, Set.of())).isEmpty();

        when(publications.countAwaitingVerification()).thenReturn(4L);
        assertThat(service.pendingActions(chikaUser, Set.of("RESEARCH_MANAGE")))
                .extracting(a -> a.title() + " " + a.count())
                .containsExactly("Publications to verify 4", "Overdue grant reports 1");
    }

    @Test
    void principalInvestigatorFilesTheReport() {
        GrantView g = service.create(adaUser, grant("Solar", GrantStatus.ONGOING, "NGN", "500", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of(11L)));
        Long reportId = service.addReportDate(g.id(), new ReportDateInput(GrantReportKind.INTERIM, LocalDate.of(2026, 12, 20))).reports().get(0).id();
        MockMultipartFile file = new MockMultipartFile("file", "interim.pdf", "application/pdf", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> service.submitReport(g.id(), reportId, tundeUser, "x", file)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.submitReport(g.id(), reportId, adaUser, "x", null)).hasMessageContaining("Attach");

        StoredDocument doc = StoredDocument.builder().storageKey("k").originalFilename("interim.pdf").sizeBytes(3).build();
        when(storage.store(file, adaUser)).thenReturn(doc);
        GrantView after = service.submitReport(g.id(), reportId, adaUser, "Progress so far", file);
        assertThat(after.reports().get(0).state()).isEqualTo("SUBMITTED");
        assertThat(after.reports().get(0).hasDocument()).isTrue();
        assertThat(service.pendingActions(adaUser, Set.of())).isEmpty();
        assertThatThrownBy(() -> service.submitReport(g.id(), reportId, adaUser, "again", file)).hasMessageContaining("already");
        assertThatThrownBy(() -> service.removeReportDate(g.id(), reportId)).hasMessageContaining("filed");
        assertThat(service.reportFile(g.id(), reportId, tundeUser, false)).isSameAs(doc);
        assertThatThrownBy(() -> service.reportFile(g.id(), reportId, chikaUser, false)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- totals ----

    @Test
    void totalsConvertEachCurrencyAtTheRateRecordedOnTheGrant() {
        service.create(adaUser, dated(grant("TETFund IBR", GrantStatus.AWARDED, "NGN", "5000000", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()), "TETFund", FunderType.TETFUND, 2026));
        service.create(adaUser, dated(grant("Wellcome A", GrantStatus.ONGOING, "USD", "10000", "1500",
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()), "Wellcome Trust", FunderType.INTERNATIONAL, 2026));
        service.create(tundeUser, dated(grant("Wellcome B", GrantStatus.COMPLETED, "USD", "2000", "800",
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()), "Wellcome Trust", FunderType.INTERNATIONAL, 2025));
        service.create(tundeUser, dated(grant("Declined", GrantStatus.DECLINED, "USD", "99999", "1500",
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()), "Gates", FunderType.INTERNATIONAL, 2026));
        service.create(tundeUser, dated(grant("Applied", GrantStatus.APPLIED, "NGN", "1", null,
                InvestigatorRole.PRINCIPAL_INVESTIGATOR, null, List.of()), "Gates", FunderType.INTERNATIONAL, 2026));

        GrantTotals all = service.totals(null);
        assertThat(all.count()).isEqualTo(3);
        assertThat(all.totalNaira()).isEqualByComparingTo("21600000"); // 5m + 10k*1500 + 2k*800
        assertThat(all.byCurrency()).extracting(c -> c.currency() + " " + c.count() + " " + c.amount().toPlainString() + " " + c.naira().toPlainString())
                .containsExactly("NGN 1 5000000.00 5000000.00", "USD 2 12000.00 16600000.00");
        assertThat(all.byFunder()).extracting(r -> r.key() + " " + r.naira().toPlainString())
                .containsExactly("Wellcome Trust 16600000.00", "TETFund 5000000.00");
        assertThat(all.byFunderType()).extracting(TotalRow::key).containsExactly("INTERNATIONAL", "TETFUND");
        assertThat(all.byDepartment()).extracting(r -> r.key() + " " + r.count()).containsExactly("Physics 2", "Chemistry 1");
        assertThat(all.byYear()).extracting(r -> r.key() + " " + r.count()).containsExactly("2026 2", "2025 1");

        GrantTotals y2025 = service.totals(2025);
        assertThat(y2025.count()).isEqualTo(1);
        assertThat(y2025.totalNaira()).isEqualByComparingTo("1600000");

        assertThat(service.csv()).startsWith("Title,Funder,Funder type").contains("Wellcome A,Wellcome Trust,INTERNATIONAL,ONGOING,10000.00,USD,1500");
    }

    // ---- helpers ----

    private static GrantInput grant(String title, GrantStatus status, String currency, String amount, String rate,
                                    InvestigatorRole myRole, Long piId, List<Long> coIds) {
        return new GrantInput(title, "TETFund", FunderType.TETFUND, new BigDecimal(amount), currency, rate == null ? null : new BigDecimal(rate),
                null, null, status, myRole, piId, null, coIds, null);
    }

    private static GrantInput dated(GrantInput g, String funder, FunderType type, int year) {
        return new GrantInput(g.title(), funder, type, g.amount(), g.currency(), g.rateToNaira(), LocalDate.of(year, 3, 1),
                LocalDate.of(year + 2, 2, 28), g.status(), g.myRole(), g.piStaffProfileId(), g.externalPiName(), g.coInvestigatorIds(), null);
    }

    private static StaffProfile staff(Long id, User u, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).orgUnit(unit)
                .category(StaffCategory.ACADEMIC).employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }

    private static OrgUnit unit(Long id, String name) {
        OrgUnit u = OrgUnit.builder().name(name).code(name).type(OrgUnitType.DEPARTMENT).build();
        u.setId(id);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase()).firstName(first).lastName(last).build();
        u.setId(id);
        return u;
    }
}
