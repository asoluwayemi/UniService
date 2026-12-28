package com.uniservice.medical.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Adds the staff share of the health insurance premium to the payslip and records the university's share on top. */
@Component
@RequiredArgsConstructor
public class HealthInsurancePayslipContributor implements PayslipContributor {

    private final HealthInsurancePayroll payroll;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        return payroll.payrollCharge(staff, period, basic).map(c -> {
            List<Line> lines = c.employeeShare().signum() > 0
                    ? List.of(new Line("Health insurance – " + c.scheme().getName(), ComponentType.DEDUCTION,
                            c.employeeShare(), HealthInsurancePayroll.REF + c.enrolment().getId()))
                    : List.of();
            return new Contribution(lines, BigDecimal.ZERO, BigDecimal.ZERO, c.employerShare());
        }).orElse(Contribution.none());
    }
}
