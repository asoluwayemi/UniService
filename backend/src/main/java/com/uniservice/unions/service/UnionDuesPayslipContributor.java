package com.uniservice.unions.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Adds union dues (check-off) to each member's payslip. */
@Component
@RequiredArgsConstructor
public class UnionDuesPayslipContributor implements PayslipContributor {

    private final UnionDuesPayrollService dues;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        return dues.payrollLine(staff, period, basic)
                .map(l -> new Contribution(List.of(new Line(l.name(), ComponentType.DEDUCTION, l.amount(), l.reference())),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                .orElse(Contribution.none());
    }
}
