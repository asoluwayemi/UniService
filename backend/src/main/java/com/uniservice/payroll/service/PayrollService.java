package com.uniservice.payroll.service;

import com.uniservice.auth.entity.User;
import com.uniservice.payroll.dto.PayrollDtos.*;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.*;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PayrollService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final SalaryScaleRepository scales;
    private final PayComponentRepository components;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final StaffProfileRepository staffProfiles;
    /** Per-staff extras such as pension and benefit premiums; empty when no module provides any. */
    private final List<PayslipContributor> contributors;
    private final ApplicationEventPublisher events;
    /** Reasons to leave someone out of a run, such as a salary hold pending verification; empty when none apply. */
    private List<PayrollHold> holds = List.of();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHolds(List<PayrollHold> holds) {
        this.holds = holds == null ? List.of() : holds;
    }

    // ---- salary scales ----

    @Transactional(readOnly = true)
    public List<SalaryScaleResponse> listScales() {
        return scales.findAllByOrderByGradeLevelAscGradeStepAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public SalaryScaleResponse saveScale(SalaryScaleRequest request, User actor) {
        SalaryScale scale = scales.findByGradeLevelAndGradeStep(request.gradeLevel(), request.gradeStep())
                .orElseGet(() -> SalaryScale.builder().gradeLevel(request.gradeLevel()).gradeStep(request.gradeStep())
                        .annualBasic(BigDecimal.ZERO).build());
        if (scale.getId() == null) scale.setCreatedBy(actor.getUsername());
        scale.setAnnualBasic(request.annualBasic().setScale(2, RoundingMode.HALF_UP));
        scale.setUpdatedBy(actor.getUsername());
        scale.setUpdatedAt(Instant.now());
        return toResponse(scales.save(scale));
    }

    // ---- components ----

    @Transactional(readOnly = true)
    public List<PayComponentResponse> listComponents() {
        return components.findAllByOrderByComponentTypeAscNameAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public PayComponentResponse createComponent(PayComponentRequest request, User actor) {
        if (components.existsByNameIgnoreCase(request.name().trim())) {
            throw new IllegalArgumentException("A component named '" + request.name().trim() + "' already exists");
        }
        validateComponent(request);
        PayComponent c = PayComponent.builder().build();
        applyComponent(c, request);
        c.setCreatedBy(actor.getUsername());
        c.setUpdatedBy(actor.getUsername());
        return toResponse(components.save(c));
    }

    @Transactional
    public PayComponentResponse updateComponent(Long id, PayComponentRequest request, User actor) {
        PayComponent c = components.findById(id).orElseThrow(() -> new IllegalArgumentException("Component not found"));
        validateComponent(request);
        applyComponent(c, request);
        c.setUpdatedBy(actor.getUsername());
        c.setUpdatedAt(Instant.now());
        return toResponse(components.save(c));
    }

    private void validateComponent(PayComponentRequest r) {
        if (r.calcMode() == CalcMode.PERCENT_OF_BASIC && r.value().compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("A percentage cannot exceed 100");
        }
    }

    private void applyComponent(PayComponent c, PayComponentRequest r) {
        c.setName(r.name().trim());
        c.setComponentType(r.componentType());
        c.setCalcMode(r.calcMode());
        c.setValue(r.value());
        c.setActive(r.active());
    }

    // ---- runs ----

    @Transactional(readOnly = true)
    public List<PayrollRunResponse> listRuns() {
        return runs.findAllByOrderByPeriodDesc().stream().map(this::toResponse).toList();
    }

    /**
     * Calculates payslips for every active staff member with a grade level and step that has a salary scale.
     * Staff without one are counted as skipped. A draft run for the same period is recalculated; a finalized
     * run is immutable.
     */
    @Transactional
    public PayrollRunResponse generate(GenerateRunRequest request, User actor) {
        PayrollRun run = runs.findByPeriod(request.period()).orElse(null);
        if (run != null && run.getStatus() == RunStatus.FINALIZED) {
            throw new IllegalArgumentException("Payroll for " + request.period() + " is already finalized");
        }
        if (run == null) {
            run = PayrollRun.builder().period(request.period()).build();
            run.setCreatedBy(actor.getUsername());
        } else {
            payslips.deleteByRun(run);
            payslips.flush();
        }
        run = runs.save(run);

        List<PayComponent> active = components.findByActiveTrueOrderByIdAsc();
        BigDecimal totalGross = BigDecimal.ZERO, totalDeductions = BigDecimal.ZERO, totalNet = BigDecimal.ZERO;
        int count = 0, skipped = 0;
        List<String> held = new ArrayList<>();

        for (StaffProfile staff : staffProfiles.findAll()) {
            if (staff.getEmploymentStatus() != EmploymentStatus.ACTIVE
                    && staff.getEmploymentStatus() != EmploymentStatus.ON_LEAVE) {
                continue;
            }
            String holdReason = holdReason(staff);
            if (holdReason != null) {
                held.add(staffLabel(staff) + ": " + holdReason);
                continue;
            }
            SalaryScale scale = (staff.getGradeLevel() == null || staff.getGradeStep() == null) ? null
                    : scales.findByGradeLevelAndGradeStep(staff.getGradeLevel(), staff.getGradeStep()).orElse(null);
            if (scale == null) {
                skipped++;
                continue;
            }
            Payslip slip = buildPayslip(run, staff, scale, active, actor);
            payslips.save(slip);
            totalGross = totalGross.add(slip.getGross());
            totalDeductions = totalDeductions.add(slip.getTotalDeductions());
            totalNet = totalNet.add(slip.getNet());
            count++;
        }

        run.setStaffCount(count);
        run.setSkippedCount(skipped);
        run.setHeldCount(held.size());
        run.setHeldStaff(held.isEmpty() ? null : String.join("\n", held));
        run.setTotalGross(totalGross);
        run.setTotalDeductions(totalDeductions);
        run.setTotalNet(totalNet);
        run.setUpdatedBy(actor.getUsername());
        run.setUpdatedAt(Instant.now());
        return toResponse(runs.save(run));
    }

    Payslip buildPayslip(PayrollRun run, StaffProfile staff, SalaryScale scale, List<PayComponent> active, User actor) {
        BigDecimal basic = scale.getAnnualBasic().divide(TWELVE, 2, RoundingMode.HALF_UP);
        Payslip slip = Payslip.builder().run(run).staffProfile(staff).basic(basic).lines(new ArrayList<>()).build();
        slip.setCreatedBy(actor.getUsername());
        BigDecimal allowances = BigDecimal.ZERO, deductions = BigDecimal.ZERO;
        for (PayComponent c : active) {
            BigDecimal amount = c.getCalcMode() == CalcMode.FIXED
                    ? c.getValue().setScale(2, RoundingMode.HALF_UP)
                    : basic.multiply(c.getValue()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            slip.getLines().add(PayslipLine.builder().payslip(slip).name(c.getName())
                    .componentType(c.getComponentType()).amount(amount).build());
            if (c.getComponentType() == ComponentType.ALLOWANCE) allowances = allowances.add(amount);
            else deductions = deductions.add(amount);
        }
        YearMonth period = YearMonth.parse(run.getPeriod());
        for (PayslipContributor contributor : contributors) {
            PayslipContributor.Contribution extra = contributor.contribute(staff, period, basic, allowances);
            for (PayslipContributor.Line line : extra.lines()) {
                BigDecimal amount = line.amount().setScale(2, RoundingMode.HALF_UP);
                slip.getLines().add(PayslipLine.builder().payslip(slip).name(line.name())
                        .componentType(line.type()).amount(amount).reference(line.reference()).build());
                if (line.type() == ComponentType.ALLOWANCE) allowances = allowances.add(amount);
                else deductions = deductions.add(amount);
            }
            slip.setPensionEmployee(slip.getPensionEmployee().add(extra.employeePension()));
            slip.setPensionEmployer(slip.getPensionEmployer().add(extra.employerPension()));
            slip.setBenefitsEmployer(slip.getBenefitsEmployer().add(extra.employerBenefits()));
        }
        BigDecimal gross = basic.add(allowances);
        if (deductions.compareTo(gross) > 0) {
            throw new IllegalArgumentException("Deductions exceed gross pay for staff " + staff.getStaffNumber());
        }
        slip.setGross(gross);
        slip.setTotalDeductions(deductions);
        slip.setNet(gross.subtract(deductions));
        return slip;
    }

    @Transactional
    public PayrollRunResponse finalizeRun(Long runId, User actor) {
        PayrollRun run = runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("Payroll run not found"));
        if (run.getStatus() == RunStatus.FINALIZED) {
            throw new IllegalArgumentException("This payroll run is already finalized");
        }
        if (run.getStaffCount() == 0) {
            throw new IllegalArgumentException("A run with no payslips cannot be finalized");
        }
        run.setStatus(RunStatus.FINALIZED);
        run.setFinalizedBy(actor.getUsername());
        run.setFinalizedAt(Instant.now());
        run.setUpdatedBy(actor.getUsername());
        run.setUpdatedAt(Instant.now());
        PayrollRun saved = runs.save(run);
        events.publishEvent(new PayrollRunFinalizedEvent(saved.getId(), saved.getPeriod(), actor.getUsername()));
        return toResponse(saved);
    }

    // ---- payslips ----

    @Transactional(readOnly = true)
    public List<PayslipResponse> payslipsForRun(Long runId) {
        PayrollRun run = runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("Payroll run not found"));
        return payslips.findByRunOrderByStaffProfileStaffNumberAsc(run).stream().map(this::toResponse).toList();
    }

    /** A staff member's own payslips; only finalized runs are visible. */
    @Transactional(readOnly = true)
    public List<PayslipResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(p, RunStatus.FINALIZED)
                        .stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional(readOnly = true)
    public PayslipResponse getPayslip(Long id, User user, boolean isPayrollManager) {
        Payslip slip = payslips.findById(id).orElseThrow(() -> new IllegalArgumentException("Payslip not found"));
        if (!isPayrollManager) {
            boolean owner = slip.getStaffProfile().getUser().getId().equals(user.getId());
            if (!owner || slip.getRun().getStatus() != RunStatus.FINALIZED) {
                throw new AccessDeniedException("Not your payslip");
            }
        }
        return toResponse(slip);
    }

    // ---- mapping ----

    private SalaryScaleResponse toResponse(SalaryScale s) {
        return new SalaryScaleResponse(s.getId(), s.getGradeLevel(), s.getGradeStep(), s.getAnnualBasic());
    }

    private PayComponentResponse toResponse(PayComponent c) {
        return new PayComponentResponse(c.getId(), c.getName(), c.getComponentType(), c.getCalcMode(), c.getValue(), c.isActive());
    }

    private PayrollRunResponse toResponse(PayrollRun r) {
        return new PayrollRunResponse(r.getId(), r.getPeriod(), r.getStatus(), r.getStaffCount(), r.getSkippedCount(),
                r.getTotalGross(), r.getTotalDeductions(), r.getTotalNet(), r.getFinalizedBy(), r.getFinalizedAt(),
                r.getHeldCount(), r.getHeldStaff() == null || r.getHeldStaff().isBlank() ? List.of()
                        : List.of(r.getHeldStaff().split("\n")));
    }

    /** The first reason any hold gives for leaving this person out of the run, or null to pay them. */
    private String holdReason(StaffProfile staff) {
        for (PayrollHold hold : holds) {
            var reason = hold.holdReason(staff);
            if (reason.isPresent()) return reason.get();
        }
        return null;
    }

    private static String staffLabel(StaffProfile staff) {
        User u = staff.getUser();
        String name = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? staff.getStaffNumber() : name + " (" + staff.getStaffNumber() + ")";
    }

    private PayslipResponse toResponse(Payslip p) {
        User u = p.getStaffProfile().getUser();
        return new PayslipResponse(p.getId(), p.getRun().getPeriod(), p.getStaffProfile().getId(),
                u.getFirstName() + " " + u.getLastName(), p.getStaffProfile().getStaffNumber(),
                p.getBasic(), p.getGross(), p.getTotalDeductions(), p.getNet(),
                p.getLines().stream().map(l -> new PayslipLineResponse(l.getName(), l.getComponentType(), l.getAmount())).toList(),
                p.getPensionEmployee(), p.getPensionEmployer(), p.getBenefitsEmployer());
    }
}
