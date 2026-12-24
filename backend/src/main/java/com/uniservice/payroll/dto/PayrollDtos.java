package com.uniservice.payroll.dto;

import com.uniservice.payroll.entity.CalcMode;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.entity.RunStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class PayrollDtos {
    private PayrollDtos() {}

    public record SalaryScaleRequest(
            @Min(1) @Max(99) int gradeLevel, @Min(1) @Max(99) int gradeStep,
            @NotNull @DecimalMin("0.01") BigDecimal annualBasic) {}

    public record SalaryScaleResponse(Long id, int gradeLevel, int gradeStep, BigDecimal annualBasic) {}

    public record PayComponentRequest(
            @NotBlank @Size(max = 100) String name, @NotNull ComponentType componentType,
            @NotNull CalcMode calcMode, @NotNull @DecimalMin("0") BigDecimal value, boolean active) {}

    public record PayComponentResponse(
            Long id, String name, ComponentType componentType, CalcMode calcMode, BigDecimal value, boolean active) {}

    public record GenerateRunRequest(@NotBlank @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])") String period) {}

    public record PayrollRunResponse(
            Long id, String period, RunStatus status, int staffCount, int skippedCount,
            BigDecimal totalGross, BigDecimal totalDeductions, BigDecimal totalNet,
            String finalizedBy, Instant finalizedAt,
            int heldCount, List<String> held) {}

    public record PayslipLineResponse(String name, ComponentType componentType, BigDecimal amount) {}

    public record PayslipResponse(
            Long id, String period, Long staffProfileId, String staffName, String staffNumber,
            BigDecimal basic, BigDecimal gross, BigDecimal totalDeductions, BigDecimal net,
            List<PayslipLineResponse> lines,
            BigDecimal pensionEmployee, BigDecimal pensionEmployer, BigDecimal benefitsEmployer) {}
}
