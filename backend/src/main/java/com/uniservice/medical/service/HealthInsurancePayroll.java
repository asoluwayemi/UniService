package com.uniservice.medical.service;

import com.uniservice.benefits.entity.BenefitEnrollment;
import com.uniservice.benefits.entity.BenefitType;
import com.uniservice.benefits.repository.BenefitEnrollmentRepository;
import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.medical.entity.HealthInsuranceEnrolment;
import com.uniservice.medical.entity.HealthScheme;
import com.uniservice.medical.repository.HealthInsuranceEnrolmentRepository;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.entity.PayComponent;
import com.uniservice.payroll.entity.SalaryScale;
import com.uniservice.payroll.repository.PayComponentRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The staff share of the health insurance premium, deducted through payroll. Only enrolments on a scheme HR keeps are
 * deducted. When someone already has a manual health deduction (a standing deduction or pay component named NHIS,
 * HMO or health, or a health benefit plan with a staff cost) this one is left out, so nobody pays twice, and they are
 * listed for HR to sort out.
 */
@Service
@RequiredArgsConstructor
public class HealthInsurancePayroll {

    public static final String REF = "HEALTH_INS:";
    static final Set<EmploymentStatus> ON_PAYROLL = EnumSet.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);
    /** Names that look like a health deduction. */
    static final Pattern HEALTH_NAME = Pattern.compile("(?i)\\b(nhis|nhia|hmo|health|medical\\s+(insurance|scheme|cover))\\b");
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final HealthInsuranceEnrolmentRepository enrolments;
    private final StandingDeductionRepository standingDeductions;
    private final BenefitEnrollmentRepository benefitEnrollments;
    private final PayComponentRepository payComponents;
    private final SalaryScaleRepository scales;

    public record Charge(HealthInsuranceEnrolment enrolment, HealthScheme scheme, BigDecimal basic, BigDecimal premium,
                         BigDecimal employeeShare, BigDecimal employerShare, List<String> manualDeductions) {
        public boolean deducted() { return manualDeductions.isEmpty(); }
    }

    /** What a member owes for the month on their enrolment, or empty if nothing is due. */
    @Transactional(readOnly = true)
    public Optional<Charge> charge(StaffProfile staff, YearMonth period, BigDecimal basic) {
        if (!ON_PAYROLL.contains(staff.getEmploymentStatus())) return Optional.empty();
        return enrolments.findByStaffProfile(staff).flatMap(e -> charge(e, period, basic));
    }

    public Optional<Charge> charge(HealthInsuranceEnrolment e, YearMonth period, BigDecimal basic) {
        HealthScheme scheme = e.getHealthScheme();
        if (scheme == null || !e.coversAnyOf(period) || !scheme.inForceDuring(period)) return Optional.empty();
        BigDecimal premium = scheme.monthlyPremium(basic);
        if (premium.signum() <= 0) return Optional.empty();
        return Optional.of(new Charge(e, scheme, basic, premium, scheme.employeeShare(basic), scheme.employerShare(basic),
                manualDeductions(e.getStaffProfile(), period)));
    }

    /** The payslip line for the month, unless a manual health deduction already covers it. */
    @Transactional(readOnly = true)
    public Optional<Charge> payrollCharge(StaffProfile staff, YearMonth period, BigDecimal basic) {
        return charge(staff, period, basic).filter(Charge::deducted);
    }

    /** Names of deductions set up by hand that look like health insurance, for the month. */
    @Transactional(readOnly = true)
    public List<String> manualDeductions(StaffProfile staff, YearMonth period) {
        List<String> out = new ArrayList<>();
        String p = period.toString();
        for (StandingDeduction d : standingDeductions.findByStaffProfileOrderByStartPeriodDesc(staff)) {
            boolean running = d.getStartPeriod().compareTo(p) <= 0 && (d.getEndPeriod() == null || d.getEndPeriod().compareTo(p) >= 0);
            if (running && looksLikeHealth(d.getName())) out.add("Standing deduction: " + d.getName());
        }
        for (BenefitEnrollment b : benefitEnrollments.findByStaffProfileOrderByStartDateDesc(staff)) {
            if (b.coversAnyOf(period) && b.getPlan().getBenefitType() == BenefitType.HEALTH_INSURANCE
                    && b.getPlan().getEmployeeMonthlyCost().signum() > 0) {
                out.add("Benefit plan: " + b.getPlan().getName());
            }
        }
        for (PayComponent c : payComponents.findByActiveTrueOrderByIdAsc()) {
            if (c.getComponentType() == ComponentType.DEDUCTION && looksLikeHealth(c.getName())) {
                out.add("Pay component for all staff: " + c.getName());
            }
        }
        return out;
    }

    /** Monthly basic pay from the salary scale, as payroll works it out; zero if the grade has no scale. */
    @Transactional(readOnly = true)
    public BigDecimal monthlyBasic(StaffProfile staff) {
        if (staff.getGradeLevel() == null || staff.getGradeStep() == null) return BigDecimal.ZERO;
        return scales.findByGradeLevelAndGradeStep(staff.getGradeLevel(), staff.getGradeStep())
                .map(SalaryScale::getAnnualBasic).map(a -> a.divide(TWELVE, 2, RoundingMode.HALF_UP))
                .orElse(BigDecimal.ZERO);
    }

    static boolean looksLikeHealth(String name) {
        return name != null && HEALTH_NAME.matcher(name).find();
    }
}
