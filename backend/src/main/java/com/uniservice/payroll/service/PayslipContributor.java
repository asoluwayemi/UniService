package com.uniservice.payroll.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.staff.entity.StaffProfile;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Adds lines to a payslip that depend on the individual staff member rather than on the global pay components,
 * such as pension contributions and benefit premiums. Implementations live outside the payroll package, so payroll
 * does not depend on them.
 */
public interface PayslipContributor {

    /**
     * @param basic      monthly basic pay
     * @param allowances total of the global allowance components for this payslip
     */
    Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances);

    /** @param reference optional tag the contributor can find again on the finalized payslip, e.g. LOAN:12 */
    record Line(String name, ComponentType type, BigDecimal amount, String reference) {
        public Line(String name, ComponentType type, BigDecimal amount) {
            this(name, type, amount, null);
        }
    }

    /** Lines to add to the payslip, plus what the employer pays on top (not part of the staff member's pay). */
    record Contribution(List<Line> lines, BigDecimal employeePension, BigDecimal employerPension, BigDecimal employerBenefits) {
        public static Contribution none() {
            return new Contribution(List.of(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }
}
