package com.uniservice.overtime.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Adds approved, unpaid overtime to each payslip as earnings. */
@Component
@RequiredArgsConstructor
public class OvertimePayslipContributor implements PayslipContributor {

    private final OvertimeService overtime;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        var lines = overtime.payrollLines(staff, period, basic).stream()
                .map(l -> new Line(l.name(), ComponentType.ALLOWANCE, l.amount(), l.reference())).toList();
        return lines.isEmpty() ? Contribution.none()
                : new Contribution(lines, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
