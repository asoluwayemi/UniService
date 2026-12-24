package com.uniservice.housing.service;

import com.uniservice.housing.entity.HousingAllocation;
import com.uniservice.housing.entity.RentCharge;
import com.uniservice.housing.repository.HousingAllocationRepository;
import com.uniservice.housing.repository.RentChargeRepository;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayslipLine;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Rent for university quarters, deducted through payroll. A month is charged when the staff member still occupies a
 * unit at the end of it, and only once: one line per payslip (the latest unit if they moved that month), and never
 * for a month already recorded as charged by a finalized run.
 */
@Service
@RequiredArgsConstructor
public class HousingRentService {

    public static final String RENT_REF = "RENT:";

    private final HousingAllocationRepository allocations;
    private final RentChargeRepository charges;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;

    public record RentLine(String name, BigDecimal amount, String reference) {}

    /** The rent line for one staff member's payslip in one month, if any is due. */
    @Transactional(readOnly = true)
    public Optional<RentLine> rentLine(StaffProfile staff, YearMonth period) {
        if (charges.existsByStaffProfileAndPeriod(staff, period.toString())) return Optional.empty();
        return allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(staff).stream()
                .filter(a -> a.occupiesAtEndOf(period))
                .max(Comparator.comparing(HousingAllocation::getOccupiedOn).thenComparing(HousingAllocation::getId))
                .filter(a -> a.getUnit().getMonthlyRent() != null && a.getUnit().getMonthlyRent().signum() > 0)
                .map(a -> new RentLine("Rent", a.getUnit().getMonthlyRent(), RENT_REF + a.getId()));
    }

    /** Records the rent on a run's payslips once the run is final. Runs inside the finalizing transaction. */
    @EventListener
    @Transactional
    public void onPayrollFinalized(PayrollRunFinalizedEvent event) {
        PayrollRun run = runs.findById(event.runId()).orElseThrow();
        Set<Long> charged = new HashSet<>();
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            StaffProfile staff = slip.getStaffProfile();
            for (PayslipLine line : slip.getLines()) {
                if (line.getReference() == null || !line.getReference().startsWith(RENT_REF)) continue;
                if (!charged.add(staff.getId()) || charges.existsByStaffProfileAndPeriod(staff, event.period())) continue;
                Long allocationId = Long.valueOf(line.getReference().substring(RENT_REF.length()));
                HousingAllocation allocation = allocations.findById(allocationId).orElse(null);
                if (allocation == null) continue;
                RentCharge c = RentCharge.builder().allocation(allocation).staffProfile(staff).period(event.period())
                        .amount(line.getAmount()).payrollRunId(run.getId()).build();
                c.setCreatedBy(event.finalizedBy());
                charges.save(c);
            }
        }
    }
}
