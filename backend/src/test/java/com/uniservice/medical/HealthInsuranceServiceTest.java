package com.uniservice.medical;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.medical.dto.HealthInsuranceDtos.*;
import com.uniservice.medical.dto.MedicalDtos.DependantInput;
import com.uniservice.medical.entity.*;
import com.uniservice.medical.repository.*;
import com.uniservice.medical.service.HealthInsurancePayroll;
import com.uniservice.medical.service.HealthInsuranceService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HealthInsuranceServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final BigDecimal BASIC = new BigDecimal("200000.00");

    @Mock private HealthSchemeRepository schemes;
    @Mock private HealthProviderRepository providers;
    @Mock private HealthInsuranceEnrolmentRepository enrolments;
    @Mock private ProviderChangeRequestRepository providerChanges;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private HealthInsurancePayroll payroll;
    @Mock private NotificationService notifications;

    private HealthInsuranceService service;
    private User adaUser;
    private User hr;
    private StaffProfile ada;
    private StaffProfile bayo;
    private HealthScheme nhis;
    private HealthProvider uch;
    private HealthProvider jericho;
    private HealthProvider notAccredited;
    private final List<HealthInsuranceEnrolment> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new HealthInsuranceService(schemes, providers, enrolments, providerChanges, staffProfiles, users, payroll,
                notifications, Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = new User();
        adaUser.setId(5L);
        adaUser.setUsername("ada@uni.edu");
        adaUser.setFirstName("Ada");
        adaUser.setLastName("Obi");
        hr = new User();
        hr.setId(9L);
        hr.setUsername("hr@uni.edu");
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1").employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(10L);
        bayo = StaffProfile.builder().staffNumber("UI/2").employmentStatus(EmploymentStatus.ACTIVE).build();
        bayo.setId(20L);
        uch = provider(1L, "UCH staff clinic");
        jericho = provider(2L, "Jericho Specialist Hospital");
        notAccredited = provider(3L, "Somewhere Else Clinic");
        nhis = HealthScheme.builder().name("NHIS formal sector").schemeType(InsuranceScheme.NHIS)
                .premiumBasis(PremiumBasis.PERCENT_OF_BASIC).premiumValue(new BigDecimal("5"))
                .employeeSharePercent(new BigDecimal("35")).maxSpouses(1).maxChildren(4).maxChildAge(18)
                .providerChangeMonths(12).effectiveFrom(LocalDate.of(2026, 1, 1)).build();
        nhis.setId(30L);
        nhis.getProviders().addAll(Set.of(uch, jericho));

        when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        when(staffProfiles.findById(20L)).thenReturn(Optional.of(bayo));
        when(schemes.findById(30L)).thenReturn(Optional.of(nhis));
        when(schemes.findAllByOrderByNameAsc()).thenReturn(List.of(nhis));
        when(providers.findById(1L)).thenReturn(Optional.of(uch));
        when(providers.findById(2L)).thenReturn(Optional.of(jericho));
        when(providers.findById(3L)).thenReturn(Optional.of(notAccredited));
        when(enrolments.findByStaffProfile(any())).thenReturn(Optional.empty());
        when(enrolments.save(any())).thenAnswer(inv -> {
            HealthInsuranceEnrolment e = inv.getArgument(0);
            if (e.getId() == null) e.setId(100L + saved.size());
            saved.add(e);
            return e;
        });
        when(providerChanges.save(any())).thenAnswer(inv -> {
            ProviderChangeRequest r = inv.getArgument(0);
            r.setId(500L);
            return r;
        });
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        when(payroll.monthlyBasic(any())).thenReturn(BASIC);
        when(payroll.manualDeductions(any(), any())).thenReturn(List.of());
    }

    // ---- self-enrolment ----

    @Test
    void mine_offersOpenSchemes_withWhatTheMemberWouldPay() {
        MyInsurance mine = service.mine(adaUser);

        assertThat(mine.enrolment()).isNull();
        assertThat(mine.schemes()).singleElement().satisfies(s -> {
            assertThat(s.monthlyPremium()).isEqualByComparingTo("10000.00");
            assertThat(s.employeeShare()).isEqualByComparingTo("3500.00");
            assertThat(s.providers()).extracting(ProviderOption::name)
                    .containsExactly("Jericho Specialist Hospital", "UCH staff clinic");
        });
    }

    @Test
    void enrol_withSpouseAndFourChildren_waitsForCards_andTellsHr() {
        EnrolmentView v = service.enrol(adaUser, new Enrol(30L, 1L, List.of(spouse(), child("A"), child("B"), child("C"), child("D"))));

        assertThat(v.schemeName()).isEqualTo("NHIS formal sector");
        assertThat(v.providerName()).isEqualTo("UCH staff clinic");
        assertThat(v.dependants()).hasSize(5);
        assertThat(v.awaitingCards()).isTrue();
        assertThat(v.selfEnrolled()).isTrue();
        assertThat(v.employeeShare()).isEqualByComparingTo("3500.00");
        assertThat(saved.get(0).getStartDate()).isEqualTo(TODAY);
        verify(notifications).notify(eq(hr), contains("enrolled on NHIS formal sector"), eq("/health-insurance"));
    }

    @Test
    void enrol_overTheDependantLimit_isRefused() {
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L,
                List.of(child("A"), child("B"), child("C"), child("D"), child("E")))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at most 4 children");
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L, List.of(spouse(), spouse()))))
                .hasMessageContaining("at most 1 spouse");
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L,
                List.of(new DependantInput("Mama Obi", DependantRelationship.PARENT, null)))))
                .hasMessageContaining("only a spouse and children");
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L,
                List.of(new DependantInput("Grown Obi", DependantRelationship.CHILD, TODAY.minusYears(20))))))
                .hasMessageContaining("up to the age of 18");
        verify(enrolments, never()).save(any());
    }

    @Test
    void enrol_withAProviderTheSchemeDoesNotAccredit_isRefused() {
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 3L, List.of())))
                .hasMessageContaining("not accredited");
    }

    @Test
    void enrol_whenAlreadyEnrolled_isRefused_butAfterCoverEndedIsAllowed() {
        HealthInsuranceEnrolment current = enrolled(ada, uch, TODAY.minusMonths(2));
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(current));
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L, List.of())))
                .hasMessageContaining("already enrolled");

        current.setEndDate(TODAY.minusDays(1));
        current.setMembershipNumber("OLD-1");
        EnrolmentView v = service.enrol(adaUser, new Enrol(30L, 2L, List.of()));
        assertThat(v.endDate()).isNull();
        assertThat(v.membershipNumber()).isNull();
        assertThat(v.startDate()).isEqualTo(TODAY);
    }

    @Test
    void enrol_whenSchemeIsClosed_isRefused() {
        nhis.setActive(false);
        assertThatThrownBy(() -> service.enrol(adaUser, new Enrol(30L, 1L, List.of())))
                .hasMessageContaining("not open for enrolment");
    }

    @Test
    void hr_canMoveAHandRecordedEnrolmentOntoAScheme_keepingCardsAndDependants() {
        HealthInsuranceEnrolment legacy = HealthInsuranceEnrolment.builder().staffProfile(bayo).scheme(InsuranceScheme.NHIS)
                .membershipNumber("NHIS-9").startDate(LocalDate.of(2024, 1, 1)).build();
        legacy.setId(77L);
        legacy.getDependants().add(InsuranceDependant.builder().enrolment(legacy).fullName("Kid Ade")
                .relationship(DependantRelationship.CHILD).cardNumber("NHIS-9-1").build());
        when(enrolments.findByStaffProfile(bayo)).thenReturn(Optional.of(legacy));

        EnrolmentView v = service.adminEnrol(new AdminEnrol(20L, 30L, 2L, null, null), hr);

        assertThat(v.schemeId()).isEqualTo(30L);
        assertThat(v.membershipNumber()).isEqualTo("NHIS-9");
        assertThat(v.startDate()).isEqualTo(LocalDate.of(2024, 1, 1));
        assertThat(v.dependants()).singleElement().satisfies(d -> assertThat(d.cardNumber()).isEqualTo("NHIS-9-1"));
    }

    // ---- cards ----

    @Test
    void recordCards_setsEachPersonsNumber_andTellsTheMemberOnceAllAreIn() {
        HealthInsuranceEnrolment e = enrolled(ada, uch, TODAY.minusMonths(1));
        InsuranceDependant kid = InsuranceDependant.builder().enrolment(e).fullName("Kid Obi").relationship(DependantRelationship.CHILD).build();
        kid.setId(61L);
        e.getDependants().add(kid);
        when(enrolments.findById(e.getId())).thenReturn(Optional.of(e));

        EnrolmentView partial = service.recordCards(e.getId(), new RecordCards("NHIS-1", List.of()));
        assertThat(partial.awaitingCards()).isTrue();
        verify(notifications, never()).notify(eq(adaUser), anyString(), anyString());

        EnrolmentView done = service.recordCards(e.getId(), new RecordCards(null, List.of(new DependantCard(61L, " NHIS-1-A "))));
        assertThat(done.awaitingCards()).isFalse();
        assertThat(done.membershipNumber()).isEqualTo("NHIS-1");
        assertThat(done.dependants().get(0).cardNumber()).isEqualTo("NHIS-1-A");
        verify(notifications).notify(eq(adaUser), contains("card numbers"), eq("/my-health"));

        assertThatThrownBy(() -> service.recordCards(e.getId(), new RecordCards(null, List.of(new DependantCard(999L, "X")))))
                .hasMessageContaining("not on this enrolment");
    }

    // ---- provider changes ----

    @Test
    void providerChange_isRefusedInsideTheWaitingPeriod() {
        HealthInsuranceEnrolment e = enrolled(ada, uch, TODAY.minusMonths(3));
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.requestProviderChange(adaUser, new ProviderChangeInput(2L, "Closer to home")))
                .hasMessageContaining("every 12 months").hasMessageContaining(TODAY.minusMonths(3).plusMonths(12).toString());
        MyInsurance mine = service.mine(adaUser);
        assertThat(mine.canRequestProviderChange()).isFalse();
        assertThat(mine.providerChangeFrom()).isEqualTo(TODAY.plusMonths(9));
    }

    @Test
    void providerChange_afterTheWaitingPeriod_goesToHr_andApprovalMovesTheMember() {
        HealthInsuranceEnrolment e = enrolled(ada, uch, TODAY.minusMonths(13));
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(e));

        assertThat(service.mine(adaUser).canRequestProviderChange()).isTrue();
        assertThatThrownBy(() -> service.requestProviderChange(adaUser, new ProviderChangeInput(1L, "Same")))
                .hasMessageContaining("already your provider");
        assertThatThrownBy(() -> service.requestProviderChange(adaUser, new ProviderChangeInput(3L, "Elsewhere")))
                .hasMessageContaining("not accredited");

        ProviderChangeResponse r = service.requestProviderChange(adaUser, new ProviderChangeInput(2L, "Closer to home"));
        assertThat(r.status()).isEqualTo(ProviderChangeStatus.PENDING);
        assertThat(r.fromProviderName()).isEqualTo("UCH staff clinic");
        verify(notifications).notify(eq(hr), contains("Jericho"), eq("/health-insurance"));

        ProviderChangeRequest stored = ProviderChangeRequest.builder().enrolment(e).staffProfile(ada).fromProvider(uch)
                .toProvider(jericho).reason("Closer to home").build();
        stored.setId(500L);
        when(providerChanges.findById(500L)).thenReturn(Optional.of(stored));
        assertThatThrownBy(() -> service.decideProviderChange(500L, false, " ", hr)).hasMessageContaining("Say why");

        ProviderChangeResponse approved = service.decideProviderChange(500L, true, null, hr);
        assertThat(approved.status()).isEqualTo(ProviderChangeStatus.APPROVED);
        assertThat(e.getPrimaryProvider()).isSameAs(jericho);
        assertThat(e.getProviderSince()).isEqualTo(TODAY);
        verify(notifications).notify(eq(adaUser), contains("approved"), eq("/my-health"));
        assertThatThrownBy(() -> service.decideProviderChange(500L, true, null, hr)).hasMessageContaining("already been dealt with");
    }

    @Test
    void providerChange_secondPendingRequest_isRefused() {
        HealthInsuranceEnrolment e = enrolled(ada, uch, TODAY.minusYears(2));
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(e));
        when(providerChanges.existsByEnrolmentAndStatus(e, ProviderChangeStatus.PENDING)).thenReturn(true);

        assertThatThrownBy(() -> service.requestProviderChange(adaUser, new ProviderChangeInput(2L, "Again")))
                .hasMessageContaining("already have a provider change");
    }

    // ---- reports ----

    @Test
    void summary_countsEnrolledAgainstStaffOnPayroll_perSchemeAndProvider() {
        StaffProfile left = StaffProfile.builder().staffNumber("UI/3").employmentStatus(EmploymentStatus.SEPARATED).build();
        left.setId(30L);
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bayo));
        HealthInsuranceEnrolment e = enrolled(ada, uch, TODAY.minusMonths(1));
        e.getDependants().add(InsuranceDependant.builder().enrolment(e).fullName("Kid").relationship(DependantRelationship.CHILD).build());
        when(enrolments.findAllNewestFirst()).thenReturn(List.of(e, enrolled(left, jericho, TODAY.minusYears(1))));

        Summary s = service.summary();

        assertThat(s.staffOnPayroll()).isEqualTo(2);
        assertThat(s.enrolled()).isEqualTo(1);
        assertThat(s.notEnrolled()).isEqualTo(1);
        assertThat(s.awaitingCards()).isEqualTo(1);
        assertThat(s.byScheme()).singleElement().satisfies(g -> {
            assertThat(g.name()).isEqualTo("NHIS formal sector");
            assertThat(g.members()).isEqualTo(1);
            assertThat(g.dependants()).isEqualTo(1);
        });
        assertThat(s.byProvider()).extracting(GroupCount::name).containsExactly("UCH staff clinic");
        assertThat(service.notEnrolled()).extracting(NotEnrolled::staffNumber).containsExactly("UI/2");
    }

    @Test
    void premiumSchedule_totalsPerScheme_andExportsCsv() {
        HealthInsuranceEnrolment a = enrolled(ada, uch, TODAY.minusMonths(1));
        HealthInsuranceEnrolment b = enrolled(bayo, jericho, TODAY.minusMonths(1));
        when(enrolments.findAllNewestFirst()).thenReturn(List.of(a, b));
        YearMonth dec = YearMonth.of(2026, 12);
        when(payroll.charge(any(HealthInsuranceEnrolment.class), eq(dec), any())).thenAnswer(inv -> {
            HealthInsuranceEnrolment e = inv.getArgument(0);
            List<String> manual = e == b ? List.of("Standing deduction: NHIS") : List.of();
            return Optional.of(new HealthInsurancePayroll.Charge(e, nhis, BASIC, new BigDecimal("10000.00"),
                    new BigDecimal("3500.00"), new BigDecimal("6500.00"), manual));
        });

        PremiumSchedule s = service.premiumSchedule("2026-12", null);

        assertThat(s.lines()).extracting(PremiumLine::staffNumber).containsExactly("UI/1", "UI/2");
        assertThat(s.lines()).extracting(PremiumLine::deducted).containsExactly(true, false);
        assertThat(s.totals()).singleElement().satisfies(t -> {
            assertThat(t.members()).isEqualTo(2);
            assertThat(t.premium()).isEqualByComparingTo("20000.00");
            assertThat(t.employeeShare()).isEqualByComparingTo("7000.00");
            assertThat(t.employerShare()).isEqualByComparingTo("13000.00");
        });
        String csv = new String(service.premiumScheduleCsv("2026-12", null), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Period,Scheme,HMO,Staff number").contains("2026-12,NHIS formal sector,,UI/1,Ada Obi,0,200000.00,10000.00,3500.00,6500.00,Yes")
                .contains("No (manual deduction)").contains("Total (2 members, 2 lives)");
        assertThatThrownBy(() -> service.premiumSchedule("December", null)).hasMessageContaining("yyyy-MM");
    }

    // ---- helpers ----

    private HealthInsuranceEnrolment enrolled(StaffProfile staff, HealthProvider provider, LocalDate since) {
        HealthInsuranceEnrolment e = HealthInsuranceEnrolment.builder().staffProfile(staff).scheme(InsuranceScheme.NHIS)
                .healthScheme(nhis).primaryProvider(provider).providerSince(since).startDate(since).selfEnrolled(true).build();
        e.setId(staff.getId() + 1000);
        return e;
    }

    private static HealthProvider provider(Long id, String name) {
        HealthProvider p = HealthProvider.builder().name(name).providerType(ProviderType.HOSPITAL).build();
        p.setId(id);
        return p;
    }

    private static DependantInput spouse() { return new DependantInput("Chidi Obi", DependantRelationship.SPOUSE, null); }

    private static DependantInput child(String name) {
        return new DependantInput(name + " Obi", DependantRelationship.CHILD, TODAY.minusYears(5));
    }
}
