package com.uniservice.housing;

import com.uniservice.housing.entity.*;
import com.uniservice.housing.repository.HousingAllocationRepository;
import com.uniservice.housing.repository.RentChargeRepository;
import com.uniservice.housing.service.HousingPayslipContributor;
import com.uniservice.housing.service.HousingRentService;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayslipLine;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HousingRentServiceTest {

    @Mock private HousingAllocationRepository allocations;
    @Mock private RentChargeRepository charges;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;

    private HousingRentService rent;
    private HousingPayslipContributor contributor;
    private StaffProfile ada;
    private final YearMonth march = YearMonth.of(2027, 3);

    @BeforeEach
    void setUp() {
        rent = new HousingRentService(allocations, charges, runs, payslips);
        contributor = new HousingPayslipContributor(rent);
        ada = StaffProfile.builder().staffNumber("S-1").build();
        ada.setId(10L);
    }

    private HousingAllocation allocation(long id, String rentAmount, LocalDate from, LocalDate to) {
        HousingUnit u = HousingUnit.builder().estate("Staff Quarters").unitNumber(String.valueOf(id))
                .unitType(UnitType.TWO_BEDROOM_FLAT).monthlyRent(new BigDecimal(rentAmount)).status(UnitStatus.ALLOCATED).build();
        HousingAllocation a = HousingAllocation.builder().unit(u).staffProfile(ada).occupiedOn(from).vacatedOn(to).allocatedBy("x").build();
        a.setId(id);
        return a;
    }

    private List<PayslipContributor.Line> lines(YearMonth period) {
        return contributor.contribute(ada, period, new BigDecimal("300000"), BigDecimal.ZERO).lines();
    }

    @Test
    void occupantsPayTheirUnitsRentAsOneRentDeduction() {
        when(allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(ada))
                .thenReturn(List.of(allocation(5, "25000.00", LocalDate.of(2026, 1, 10), null)));

        List<PayslipContributor.Line> out = lines(march);

        assertThat(out).hasSize(1);
        assertThat(out.get(0).name()).isEqualTo("Rent");
        assertThat(out.get(0).type()).isEqualTo(ComponentType.DEDUCTION);
        assertThat(out.get(0).amount()).isEqualByComparingTo("25000");
        assertThat(out.get(0).reference()).isEqualTo("RENT:5");
    }

    @Test
    void movingUnitsWithinAMonthStillDeductsRentOnlyOnce() {
        HousingAllocation old = allocation(5, "20000.00", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 3, 31));
        HousingAllocation now = allocation(6, "30000.00", LocalDate.of(2027, 3, 31), null);
        when(allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(ada)).thenReturn(List.of(now, old));

        List<PayslipContributor.Line> out = lines(march);

        assertThat(out).hasSize(1);
        assertThat(out.get(0).reference()).isEqualTo("RENT:6");
        assertThat(out.get(0).amount()).isEqualByComparingTo("30000");
    }

    @Test
    void rentStopsOnceTheOccupantVacates() {
        HousingAllocation a = allocation(5, "25000.00", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 3, 12));
        when(allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(ada)).thenReturn(List.of(a));

        assertThat(lines(YearMonth.of(2027, 2))).hasSize(1);
        assertThat(lines(march)).isEmpty();
        assertThat(lines(YearMonth.of(2027, 4))).isEmpty();
    }

    @Test
    void noRentBeforeOccupationOrForStaffWithoutQuarters() {
        when(allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(ada))
                .thenReturn(List.of(allocation(5, "25000.00", LocalDate.of(2027, 4, 2), null)));
        assertThat(lines(march)).isEmpty();
        assertThat(lines(YearMonth.of(2027, 4))).hasSize(1);

        when(allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(ada)).thenReturn(List.of());
        assertThat(contributor.contribute(ada, march, BigDecimal.TEN, BigDecimal.ZERO))
                .isEqualTo(PayslipContributor.Contribution.none());
    }

    @Test
    void aMonthAlreadyChargedIsNeverDeductedAgain() {
        when(charges.existsByStaffProfileAndPeriod(ada, "2027-03")).thenReturn(true);
        assertThat(lines(march)).isEmpty();
        verifyNoInteractions(allocations);
    }

    @Test
    void finalizingARunRecordsEachRentOnceAndSkipsMonthsAlreadyCharged() {
        HousingAllocation a = allocation(5, "25000.00", LocalDate.of(2026, 1, 1), null);
        PayrollRun run = PayrollRun.builder().period("2027-03").build();
        run.setId(1L);
        Payslip slip = Payslip.builder().run(run).staffProfile(ada).lines(new ArrayList<>()).build();
        slip.getLines().add(PayslipLine.builder().payslip(slip).name("Rent").componentType(ComponentType.DEDUCTION)
                .amount(new BigDecimal("25000.00")).reference("RENT:5").build());
        // a stray duplicate line must not produce a second charge
        slip.getLines().add(PayslipLine.builder().payslip(slip).name("Rent").componentType(ComponentType.DEDUCTION)
                .amount(new BigDecimal("25000.00")).reference("RENT:5").build());
        slip.getLines().add(PayslipLine.builder().payslip(slip).name("Loan").componentType(ComponentType.DEDUCTION)
                .amount(BigDecimal.TEN).reference("LOAN:3").build());
        when(runs.findById(1L)).thenReturn(Optional.of(run));
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)).thenReturn(List.of(slip));
        when(allocations.findById(5L)).thenReturn(Optional.of(a));

        rent.onPayrollFinalized(new PayrollRunFinalizedEvent(1L, "2027-03", "payroll"));

        ArgumentCaptor<RentCharge> saved = ArgumentCaptor.forClass(RentCharge.class);
        verify(charges, times(1)).save(saved.capture());
        assertThat(saved.getValue().getPeriod()).isEqualTo("2027-03");
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("25000");
        assertThat(saved.getValue().getPayrollRunId()).isEqualTo(1L);

        // an event delivered twice records nothing more
        when(charges.existsByStaffProfileAndPeriod(ada, "2027-03")).thenReturn(true);
        rent.onPayrollFinalized(new PayrollRunFinalizedEvent(1L, "2027-03", "payroll"));
        verify(charges, times(1)).save(any());
    }
}
