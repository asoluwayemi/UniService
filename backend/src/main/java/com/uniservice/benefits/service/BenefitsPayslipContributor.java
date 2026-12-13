package com.uniservice.benefits.service;

import com.uniservice.benefits.entity.BenefitEnrollment;
import com.uniservice.benefits.entity.PensionAccount;
import com.uniservice.benefits.entity.PensionBasis;
import com.uniservice.benefits.entity.PensionSettings;
import com.uniservice.benefits.repository.BenefitEnrollmentRepository;
import com.uniservice.benefits.repository.PensionAccountRepository;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Adds each staff member's pension contribution (if they have an RSA and are not exempt) and the staff share of every
 * benefit plan covering any part of the month to their payslip, and records what the university pays on top.
 */
@Component
@RequiredArgsConstructor
public class BenefitsPayslipContributor implements PayslipContributor {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final PensionSettingsProvider settingsProvider;
    private final PensionAccountRepository accounts;
    private final BenefitEnrollmentRepository enrollments;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        List<Line> lines = new ArrayList<>();
        BigDecimal employeePension = BigDecimal.ZERO, employerPension = BigDecimal.ZERO, employerBenefits = BigDecimal.ZERO;

        Optional<PensionAccount> account = accounts.findByStaffProfile(staff);
        if (account.isPresent() && !account.get().isExempt()) {
            PensionSettings s = settingsProvider.get();
            BigDecimal base = s.getBasis() == PensionBasis.BASIC ? basic : basic.add(allowances);
            employeePension = percent(base, s.getEmployeeRate());
            employerPension = percent(base, s.getEmployerRate());
            if (employeePension.signum() > 0) {
                lines.add(new Line("Pension (" + s.getEmployeeRate().stripTrailingZeros().toPlainString() + "%)",
                        ComponentType.DEDUCTION, employeePension));
            }
        }

        for (BenefitEnrollment e : enrollments.findByStaffProfileOrderByStartDateDesc(staff)) {
            if (!e.coversAnyOf(period)) continue;
            if (e.getPlan().getEmployeeMonthlyCost().signum() > 0) {
                lines.add(new Line(e.getPlan().getName(), ComponentType.DEDUCTION, e.getPlan().getEmployeeMonthlyCost()));
            }
            employerBenefits = employerBenefits.add(e.getPlan().getEmployerMonthlyCost());
        }
        return new Contribution(lines, employeePension, employerPension, employerBenefits);
    }

    private static BigDecimal percent(BigDecimal base, BigDecimal rate) {
        return base.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }
}
