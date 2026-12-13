package com.uniservice.benefits.service;

import com.uniservice.auth.entity.User;
import com.uniservice.benefits.dto.BenefitsDtos.*;
import com.uniservice.benefits.entity.BenefitEnrollment;
import com.uniservice.benefits.entity.BenefitPlan;
import com.uniservice.benefits.entity.PensionAccount;
import com.uniservice.benefits.entity.PensionSettings;
import com.uniservice.benefits.repository.BenefitEnrollmentRepository;
import com.uniservice.benefits.repository.BenefitPlanRepository;
import com.uniservice.benefits.repository.PensionAccountRepository;
import com.uniservice.benefits.repository.PensionSettingsRepository;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.entity.SalaryScale;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class BenefitsService {

    /** The National Pension Commission's RSA PIN format: PEN followed by 12 digits. */
    private static final Pattern RSA_PIN = Pattern.compile("PEN\\d{12}");
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final PensionSettingsRepository settingsRepository;
    private final PensionSettingsProvider settingsProvider;
    private final PensionAccountRepository accounts;
    private final BenefitPlanRepository plans;
    private final BenefitEnrollmentRepository enrollments;
    private final StaffProfileRepository staffProfiles;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final SalaryScaleRepository scales;
    private final Clock clock;

    // ---- settings ----

    @Transactional(readOnly = true)
    public SettingsResponse settings() {
        return toResponse(settingsProvider.get());
    }

    /** Takes effect from the next payroll run that is generated or recalculated; finalized payslips do not change. */
    @Transactional
    public SettingsResponse updateSettings(SettingsRequest r, User actor) {
        PensionSettings s = settingsRepository.findFirstByOrderByIdAsc().orElseGet(PensionSettings::new);
        if (s.getId() == null) s.setCreatedBy(actor.getUsername());
        s.setEmployeeRate(r.employeeRate().setScale(2, RoundingMode.HALF_UP));
        s.setEmployerRate(r.employerRate().setScale(2, RoundingMode.HALF_UP));
        s.setBasis(r.basis());
        s.setGratuityMonthsPerYear(r.gratuityMonthsPerYear().setScale(2, RoundingMode.HALF_UP));
        s.setGratuityMinYears(r.gratuityMinYears());
        s.setUpdatedBy(actor.getUsername());
        s.setUpdatedAt(Instant.now());
        return toResponse(settingsRepository.save(s));
    }

    // ---- pension accounts ----

    @Transactional(readOnly = true)
    public List<PensionAccountResponse> pensionAccounts() {
        return staffProfiles.findAll().stream()
                .filter(p -> p.getEmploymentStatus() != EmploymentStatus.SEPARATED)
                .sorted(Comparator.comparing(StaffProfile::getStaffNumber, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(p -> toResponse(p, accounts.findByStaffProfile(p).orElse(null)))
                .toList();
    }

    @Transactional
    public PensionAccountResponse saveAccount(Long staffProfileId, PensionAccountRequest r, User actor) {
        StaffProfile profile = findStaff(staffProfileId);
        if (r.exempt()) {
            if (blank(r.exemptionReason())) {
                throw new IllegalArgumentException("Give a reason for the exemption");
            }
        } else {
            requirePfaAndPin(r.pfaName(), r.rsaPin());
        }
        PensionAccount a = accounts.findByStaffProfile(profile).orElseGet(() -> PensionAccount.builder().staffProfile(profile).build());
        if (a.getId() == null) a.setCreatedBy(actor.getUsername());
        a.setPfaName(blank(r.pfaName()) ? null : r.pfaName().trim());
        a.setRsaPin(blank(r.rsaPin()) ? null : normalisePin(r.rsaPin()));
        a.setExempt(r.exempt());
        a.setExemptionReason(r.exempt() ? r.exemptionReason().trim() : null);
        return toResponse(profile, saveAccount(a, actor));
    }

    @Transactional
    public PensionAccountResponse updateMyPension(MyPensionRequest r, User user) {
        StaffProfile profile = myProfile(user);
        requirePfaAndPin(r.pfaName(), r.rsaPin());
        PensionAccount a = accounts.findByStaffProfile(profile).orElseGet(() -> PensionAccount.builder().staffProfile(profile).build());
        if (a.isExempt()) {
            throw new IllegalArgumentException("You are exempt from the contributory pension scheme; contact HR to change this");
        }
        if (a.getId() == null) a.setCreatedBy(user.getUsername());
        a.setPfaName(r.pfaName().trim());
        a.setRsaPin(normalisePin(r.rsaPin()));
        return toResponse(profile, saveAccount(a, user));
    }

    // ---- plans and enrolments ----

    @Transactional(readOnly = true)
    public List<PlanResponse> listPlans() {
        LocalDate today = today();
        return plans.findAllByOrderByActiveDescNameAsc().stream().map(p -> toResponse(p, today)).toList();
    }

    @Transactional
    public PlanResponse createPlan(PlanRequest r, User actor) {
        if (plans.existsByNameIgnoreCase(r.name().trim())) {
            throw new IllegalArgumentException("A plan named '" + r.name().trim() + "' already exists");
        }
        BenefitPlan p = new BenefitPlan();
        apply(p, r);
        p.setCreatedBy(actor.getUsername());
        return savePlan(p, actor);
    }

    @Transactional
    public PlanResponse updatePlan(Long id, PlanRequest r, User actor) {
        BenefitPlan p = findPlan(id);
        if (plans.existsByNameIgnoreCaseAndIdNot(r.name().trim(), id)) {
            throw new IllegalArgumentException("A plan named '" + r.name().trim() + "' already exists");
        }
        apply(p, r);
        return savePlan(p, actor);
    }

    @Transactional(readOnly = true)
    public List<EnrollmentResponse> members(Long planId) {
        LocalDate today = today();
        return enrollments.findByPlanOrderByStartDateDesc(findPlan(planId)).stream().map(e -> toResponse(e, today)).toList();
    }

    @Transactional
    public EnrollmentResponse enroll(Long planId, EnrollRequest r, User actor) {
        BenefitPlan plan = findPlan(planId);
        if (!plan.isActive()) {
            throw new IllegalArgumentException("This plan is no longer offered");
        }
        StaffProfile profile = findStaff(r.staffProfileId());
        if (profile.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This staff member has separated from the university");
        }
        boolean overlaps = enrollments.findByPlanAndStaffProfile(plan, profile).stream()
                .anyMatch(e -> e.getEndDate() == null || !e.getEndDate().isBefore(r.startDate()));
        if (overlaps) {
            throw new IllegalArgumentException("This staff member is already covered by this plan from that date");
        }
        BenefitEnrollment e = BenefitEnrollment.builder().plan(plan).staffProfile(profile).dependants(r.dependants())
                .startDate(r.startDate()).build();
        e.setCreatedBy(actor.getUsername());
        return saveEnrollment(e, actor);
    }

    @Transactional
    public EnrollmentResponse endEnrollment(Long id, EndEnrollmentRequest r, User actor) {
        BenefitEnrollment e = enrollments.findById(id).orElseThrow(() -> new IllegalArgumentException("Enrolment not found"));
        if (e.getEndDate() != null) {
            throw new IllegalArgumentException("This cover has already ended");
        }
        if (r.endDate().isBefore(e.getStartDate())) {
            throw new IllegalArgumentException("The cover cannot end before it started");
        }
        e.setEndDate(r.endDate());
        return saveEnrollment(e, actor);
    }

    // ---- pension remittance ----

    /** What to remit to each PFA for a payroll month, from that month's payslips. */
    @Transactional(readOnly = true)
    public RemittanceResponse remittance(String period) {
        if (period == null || !period.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new IllegalArgumentException("The period must look like 2027-01");
        }
        PayrollRun run = runs.findByPeriod(period)
                .orElseThrow(() -> new IllegalArgumentException("There is no payroll run for " + period));
        List<RemittanceRow> rows = new ArrayList<>();
        Map<String, List<RemittanceRow>> byPfa = new TreeMap<>();
        BigDecimal employee = BigDecimal.ZERO, employer = BigDecimal.ZERO;
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            if (slip.getPensionEmployee().signum() == 0 && slip.getPensionEmployer().signum() == 0) continue;
            StaffProfile p = slip.getStaffProfile();
            PensionAccount a = accounts.findByStaffProfile(p).orElse(null);
            String pfa = a == null || a.getPfaName() == null ? "(no PFA on record)" : a.getPfaName();
            RemittanceRow row = new RemittanceRow(p.getId(), name(p), p.getStaffNumber(), pfa, a == null ? null : a.getRsaPin(),
                    slip.getPensionEmployee(), slip.getPensionEmployer(), slip.getPensionEmployee().add(slip.getPensionEmployer()));
            rows.add(row);
            byPfa.computeIfAbsent(pfa, k -> new ArrayList<>()).add(row);
            employee = employee.add(row.employee());
            employer = employer.add(row.employer());
        }
        List<PfaTotal> totals = byPfa.entrySet().stream().map(en -> new PfaTotal(en.getKey(), en.getValue().size(),
                en.getValue().stream().map(RemittanceRow::total).reduce(BigDecimal.ZERO, BigDecimal::add))).toList();
        return new RemittanceResponse(period, run.getStatus(), rows, totals, employee, employer, employee.add(employer));
    }

    // ---- gratuity ----

    /**
     * Gratuity estimate: monthly basic x months per completed year x completed years, once the staff member has served
     * the minimum number of years. Service counts from the date of first appointment (or the hire date).
     */
    @Transactional(readOnly = true)
    public GratuityResponse gratuity(Long staffProfileId, LocalDate asOf) {
        return computeGratuity(findStaff(staffProfileId), asOf == null ? today() : asOf);
    }

    private GratuityResponse computeGratuity(StaffProfile p, LocalDate asOf) {
        LocalDate start = p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire();
        if (start == null) {
            throw new IllegalArgumentException("Record the date of first appointment on the staff profile first");
        }
        if (p.getGradeLevel() == null || p.getGradeStep() == null) {
            throw new IllegalArgumentException("The staff member has no grade level and step");
        }
        SalaryScale scale = scales.findByGradeLevelAndGradeStep(p.getGradeLevel(), p.getGradeStep())
                .orElseThrow(() -> new IllegalArgumentException("There is no salary scale for grade level "
                        + p.getGradeLevel() + " step " + p.getGradeStep()));
        PensionSettings s = settingsProvider.get();
        int years = asOf.isBefore(start) ? 0 : Period.between(start, asOf).getYears();
        BigDecimal monthly = scale.getAnnualBasic().divide(TWELVE, 2, RoundingMode.HALF_UP);
        boolean eligible = years >= s.getGratuityMinYears() && years > 0;
        BigDecimal amount = eligible
                ? monthly.multiply(s.getGratuityMonthsPerYear()).multiply(BigDecimal.valueOf(years)).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2);
        return new GratuityResponse(p.getId(), name(p), start, asOf, years, monthly, s.getGratuityMonthsPerYear(),
                s.getGratuityMinYears(), eligible, amount);
    }

    // ---- staff self service ----

    @Transactional(readOnly = true)
    public MyBenefitsResponse mine(User user) {
        return summary(myProfile(user));
    }

    /** The same summary for HR and Finance, shown on the staff profile. */
    @Transactional(readOnly = true)
    public MyBenefitsResponse forStaff(Long staffProfileId) {
        return summary(findStaff(staffProfileId));
    }

    private MyBenefitsResponse summary(StaffProfile profile) {
        LocalDate today = today();
        BigDecimal employee = BigDecimal.ZERO, employer = BigDecimal.ZERO;
        for (Payslip slip : payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(profile, RunStatus.FINALIZED)) {
            employee = employee.add(slip.getPensionEmployee());
            employer = employer.add(slip.getPensionEmployer());
        }
        GratuityResponse gratuity;
        try {
            gratuity = computeGratuity(profile, today);
        } catch (IllegalArgumentException e) {
            gratuity = null; // missing appointment date or grade: nothing to estimate yet
        }
        List<EnrollmentResponse> mine = enrollments.findByStaffProfileOrderByStartDateDesc(profile).stream()
                .map(e -> toResponse(e, today)).toList();
        return new MyBenefitsResponse(toResponse(profile, accounts.findByStaffProfile(profile).orElse(null)),
                employee, employer, mine, gratuity, settings());
    }

    // ---- helpers ----

    private void requirePfaAndPin(String pfa, String pin) {
        if (blank(pfa) || blank(pin)) {
            throw new IllegalArgumentException("Enter both the Pension Fund Administrator and the RSA PIN");
        }
        if (!RSA_PIN.matcher(normalisePin(pin)).matches()) {
            throw new IllegalArgumentException("An RSA PIN is PEN followed by 12 digits, e.g. PEN100123456789");
        }
    }

    private static String normalisePin(String pin) {
        return pin.trim().toUpperCase(Locale.ROOT).replace(" ", "");
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
    }

    private StaffProfile findStaff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
    }

    private BenefitPlan findPlan(Long id) {
        return plans.findById(id).orElseThrow(() -> new IllegalArgumentException("Benefit plan not found"));
    }

    private static void apply(BenefitPlan p, PlanRequest r) {
        p.setName(r.name().trim());
        p.setBenefitType(r.benefitType());
        p.setProvider(r.provider());
        p.setDescription(r.description());
        p.setEmployeeMonthlyCost(r.employeeMonthlyCost().setScale(2, RoundingMode.HALF_UP));
        p.setEmployerMonthlyCost(r.employerMonthlyCost().setScale(2, RoundingMode.HALF_UP));
        p.setActive(r.active());
    }

    private PensionAccount saveAccount(PensionAccount a, User actor) {
        a.setUpdatedBy(actor.getUsername());
        a.setUpdatedAt(Instant.now());
        return accounts.save(a);
    }

    private PlanResponse savePlan(BenefitPlan p, User actor) {
        p.setUpdatedBy(actor.getUsername());
        p.setUpdatedAt(Instant.now());
        return toResponse(plans.save(p), today());
    }

    private EnrollmentResponse saveEnrollment(BenefitEnrollment e, User actor) {
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(Instant.now());
        return toResponse(enrollments.save(e), today());
    }

    private static String name(StaffProfile p) {
        return p.getUser().getFirstName() + " " + p.getUser().getLastName();
    }

    private static SettingsResponse toResponse(PensionSettings s) {
        return new SettingsResponse(s.getEmployeeRate(), s.getEmployerRate(), s.getBasis(), s.getGratuityMonthsPerYear(),
                s.getGratuityMinYears(), s.getUpdatedBy());
    }

    private static PensionAccountResponse toResponse(StaffProfile p, PensionAccount a) {
        return new PensionAccountResponse(p.getId(), name(p), p.getStaffNumber(), p.getOrgUnit() == null ? null : p.getOrgUnit().getName(),
                a != null, a == null ? null : a.getPfaName(), a == null ? null : a.getRsaPin(),
                a != null && a.isExempt(), a == null ? null : a.getExemptionReason());
    }

    private PlanResponse toResponse(BenefitPlan p, LocalDate today) {
        long members = p.getId() == null ? 0 : enrollments.findByPlanOrderByStartDateDesc(p).stream().filter(e -> e.activeOn(today)).count();
        return new PlanResponse(p.getId(), p.getName(), p.getBenefitType(), p.getProvider(), p.getDescription(),
                p.getEmployeeMonthlyCost(), p.getEmployerMonthlyCost(), p.isActive(), members);
    }

    private static EnrollmentResponse toResponse(BenefitEnrollment e, LocalDate today) {
        BenefitPlan plan = e.getPlan();
        StaffProfile p = e.getStaffProfile();
        return new EnrollmentResponse(e.getId(), plan.getId(), plan.getName(), plan.getBenefitType(), plan.getProvider(),
                plan.getEmployeeMonthlyCost(), plan.getEmployerMonthlyCost(), p.getId(), name(p), p.getStaffNumber(),
                e.getDependants(), e.getStartDate(), e.getEndDate(), e.activeOn(today));
    }
}
