package com.uniservice.unions;

import com.uniservice.auth.entity.User;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.CalcMode;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayComponentRepository;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.unions.dto.UnionDtos.*;
import com.uniservice.unions.entity.*;
import com.uniservice.unions.repository.*;
import com.uniservice.unions.service.UnionDuesPayrollService;
import com.uniservice.unions.service.UnionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UnionServiceTest {

    @Mock private StaffUnionRepository unions;
    @Mock private UnionDuesRateRepository rates;
    @Mock private UnionMembershipRepository memberships;
    @Mock private UnionDuesDeductionRepository deductions;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private SalaryScaleRepository scales;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private NotificationService notifications;
    @Mock private StandingDeductionRepository standingDeductions;
    @Mock private PayComponentRepository components;

    private final Clock clock = Clock.fixed(Instant.parse("2027-03-10T09:00:00Z"), ZoneOffset.UTC);
    private UnionService service;
    private StaffUnion asuu;
    private StaffUnion ssanu;
    private StaffProfile ada;
    private User hr;

    @BeforeEach
    void setUp() {
        UnionDuesPayrollService payroll = new UnionDuesPayrollService(memberships, rates, deductions, standingDeductions,
                components, runs, payslips);
        service = new UnionService(unions, rates, memberships, deductions, staffProfiles, scales, runs, payslips,
                notifications, payroll, clock);
        asuu = union(1L, "ASUU", StaffCategory.ACADEMIC);
        ssanu = union(2L, "SSANU", StaffCategory.NON_ACADEMIC);
        User u = User.builder().firstName("Ada").lastName("Obi").build();
        u.setId(100L);
        ada = StaffProfile.builder().staffNumber("UI/1").user(u).category(StaffCategory.ACADEMIC).build();
        ada.setId(10L);
        hr = User.builder().username("hr").build();
        hr.setId(1L);
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        when(staffProfiles.findByUser(u)).thenReturn(Optional.of(ada));
        when(unions.findById(1L)).thenReturn(Optional.of(asuu));
        when(unions.findById(2L)).thenReturn(Optional.of(ssanu));
        when(memberships.save(any(UnionMembership.class))).thenAnswer(inv -> inv.getArgument(0));
        when(rates.save(any(UnionDuesRate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(runs.findAllByOrderByPeriodDesc()).thenReturn(List.of());
    }

    private static StaffUnion union(Long id, String code, StaffCategory category) {
        StaffUnion u = StaffUnion.builder().code(code).name(code + " union").coveredCategories(EnumSet.of(category)).build();
        u.setId(id);
        return u;
    }

    @Test
    void staffCanOnlyJoinAUnionForTheirCategory() {
        assertThatThrownBy(() -> service.enrolStaff(new EnrolRequest(10L, 2L, LocalDate.of(2027, 3, 1), null), hr))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SSANU is for non-academic staff");

        MembershipResponse m = service.enrolStaff(new EnrolRequest(10L, 1L, LocalDate.of(2027, 3, 1), "Transferred"), hr);

        assertThat(m.unionCode()).isEqualTo("ASUU");
        assertThat(m.current()).isTrue();
        verify(notifications).notify(eq(ada.getUser()), contains("member of ASUU"), eq("/my-union"));
    }

    @Test
    void oneUnionAtATimeAndANewJoinMustFollowTheLastExit() {
        UnionMembership open = UnionMembership.builder().union(asuu).staffProfile(ada).joinDate(LocalDate.of(2026, 1, 1)).build();
        when(memberships.findByStaffProfileOrderByJoinDateDescIdDesc(ada)).thenReturn(List.of(open));
        assertThatThrownBy(() -> service.enrolStaff(new EnrolRequest(10L, 1L, LocalDate.of(2027, 3, 1), null), hr))
                .hasMessageContaining("already a member of ASUU");

        open.setExitDate(LocalDate.of(2027, 3, 5));
        assertThatThrownBy(() -> service.enrolStaff(new EnrolRequest(10L, 1L, LocalDate.of(2027, 3, 5), null), hr))
                .hasMessageContaining("after the last membership ended");
        assertThat(service.enrolStaff(new EnrolRequest(10L, 1L, LocalDate.of(2027, 3, 6), null), hr).current()).isTrue();
    }

    @Test
    void leaversCannotJoin() {
        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThatThrownBy(() -> service.join(new JoinRequest(1L), ada.getUser())).hasMessageContaining("on the payroll");
    }

    @Test
    void exitDateCannotBeBeforeJoining() {
        UnionMembership open = UnionMembership.builder().union(asuu).staffProfile(ada).joinDate(LocalDate.of(2027, 2, 1)).build();
        open.setId(5L);
        when(memberships.findById(5L)).thenReturn(Optional.of(open));
        assertThatThrownBy(() -> service.exitMember(5L, new ExitRequest(LocalDate.of(2027, 1, 31), null), hr))
                .hasMessageContaining("cannot be before the join date");

        MembershipResponse out = service.exitMember(5L, new ExitRequest(LocalDate.of(2027, 3, 31), "Retired"), hr);
        assertThat(out.current()).isFalse();
        assertThat(out.exitReason()).isEqualTo("Retired");
    }

    @Test
    void aNewRateCannotRewriteAFinalizedMonth() {
        PayrollRun feb = PayrollRun.builder().period("2027-02").status(RunStatus.FINALIZED).build();
        when(runs.findAllByOrderByPeriodDesc()).thenReturn(List.of(feb));

        assertThatThrownBy(() -> service.addRate(1L, new RateRequest(CalcMode.FIXED, new BigDecimal("3000"), "2027-02", null), hr))
                .hasMessageContaining("finalized up to 2027-02");

        service.addRate(1L, new RateRequest(CalcMode.FIXED, new BigDecimal("3000"), "2027-03", "Congress 2027"), hr);
        ArgumentCaptor<UnionDuesRate> saved = ArgumentCaptor.forClass(UnionDuesRate.class);
        verify(rates).save(saved.capture());
        assertThat(saved.getValue().getEffectiveFrom()).isEqualTo("2027-03");
        assertThat(saved.getValue().getRate()).isEqualByComparingTo("3000");
    }

    @Test
    void percentageRatesCannotExceedAHundred() {
        assertThatThrownBy(() -> service.addRate(1L, new RateRequest(CalcMode.PERCENT_OF_BASIC, new BigDecimal("150"), "2027-04", null), hr))
                .hasMessageContaining("cannot exceed 100");
    }

    @Test
    void remittanceGroupsFinalizedDeductionsPerUnionWithTotalsAndCsv() {
        when(runs.findByPeriod("2027-02")).thenReturn(Optional.of(PayrollRun.builder().period("2027-02").status(RunStatus.FINALIZED).build()));
        User bu = User.builder().firstName("Bola").lastName("Ade, Jr").build();
        StaffProfile bola = StaffProfile.builder().staffNumber("UI/2").user(bu).category(StaffCategory.NON_ACADEMIC).build();
        when(deductions.findByPeriodOrderByIdAsc("2027-02")).thenReturn(List.of(
                deduction(asuu, ada, "1000"), deduction(ssanu, bola, "800.5")));

        Remittance r = service.remittance("2027-02", null);

        assertThat(r.status()).isEqualTo("FINALIZED");
        assertThat(r.members()).isEqualTo(2);
        assertThat(r.total()).isEqualByComparingTo("1800.50");
        assertThat(r.unions()).extracting(RemittanceUnion::code).containsExactly("ASUU", "SSANU");
        assertThat(r.unions().get(1).rows()).singleElement().satisfies(row -> assertThat(row.staffName()).isEqualTo("Bola Ade, Jr"));

        assertThat(service.remittance("2027-02", 1L).total()).isEqualByComparingTo("1000");

        String csv = new String(service.remittanceCsv("2027-02", null), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Month,Union,Staff number,Name,Monthly basic,Rate,Dues\n");
        assertThat(csv).contains("2027-02,SSANU,UI/2,\"Bola Ade, Jr\",100000.00,1% of basic,800.50");
        assertThat(csv).contains("2027-02,Total,,2 members,,,1800.50");
        assertThat(csv).doesNotContain("Not final");
    }

    @Test
    void remittanceForAMonthWithNoRunIsEmptyAndMarkedNotFinal() {
        when(runs.findByPeriod("2027-04")).thenReturn(Optional.empty());
        Remittance r = service.remittance("2027-04", null);
        assertThat(r.status()).isEqualTo("NONE");
        assertThat(r.unions()).isEmpty();
        assertThat(new String(service.remittanceCsv("2027-04", null), StandardCharsets.UTF_8)).contains("Not final");
        assertThatThrownBy(() -> service.remittance("April", null)).hasMessageContaining("must look like");
    }

    @Test
    void myUnionShowsMembershipDuesHistoryAndUnionsOpenToMe() {
        when(unions.findAllByOrderByCodeAsc()).thenReturn(List.of(asuu, ssanu));
        when(rates.findByUnionOrderByEffectiveFromDesc(asuu)).thenReturn(List.of(UnionDuesRate.builder().union(asuu)
                .calcMode(CalcMode.PERCENT_OF_BASIC).rate(BigDecimal.ONE).effectiveFrom("2026-01").build()));

        MyUnion none = service.mine(ada.getUser());
        assertThat(none.current()).isNull();
        assertThat(none.canJoin()).extracting(UnionOption::code).containsExactly("ASUU");
        assertThat(none.canJoin().get(0).rateDescription()).isEqualTo("1% of basic");

        UnionMembership m = UnionMembership.builder().union(asuu).staffProfile(ada).joinDate(LocalDate.of(2027, 1, 1)).build();
        when(memberships.findByStaffProfileOrderByJoinDateDescIdDesc(ada)).thenReturn(List.of(m));
        when(deductions.findByStaffProfileOrderByPeriodDescIdDesc(ada)).thenReturn(List.of(deduction(asuu, ada, "1000"), deduction(asuu, ada, "1000")));

        MyUnion mine = service.mine(ada.getUser());
        assertThat(mine.current().unionCode()).isEqualTo("ASUU");
        assertThat(mine.canJoin()).isEmpty();
        assertThat(mine.totalPaid()).isEqualByComparingTo("2000");
        assertThat(mine.deductions()).hasSize(2);
    }

    private static UnionDuesDeduction deduction(StaffUnion u, StaffProfile p, String amount) {
        return UnionDuesDeduction.builder().union(u).staffProfile(p).period("2027-02").amount(new BigDecimal(amount))
                .basic(new BigDecimal("100000")).rateDescription("1% of basic").build();
    }
}
