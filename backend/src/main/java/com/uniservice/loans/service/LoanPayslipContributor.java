package com.uniservice.loans.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Adds loan installments and standing deductions to each payslip. */
@Component
@RequiredArgsConstructor
public class LoanPayslipContributor implements PayslipContributor {

    private final LoanService loans;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        var lines = loans.payrollLines(staff, period).stream()
                .map(l -> new Line(l.name(), ComponentType.DEDUCTION, l.amount(), l.reference())).toList();
        return lines.isEmpty() ? Contribution.none()
                : new Contribution(lines, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
