package com.uniservice.benefits.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.benefits.dto.BenefitsDtos.*;
import com.uniservice.benefits.service.BenefitsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/benefits")
@RequiredArgsConstructor
public class BenefitsController {
    /** Shared by HR and Finance, like payroll, so it does not require the HR step-up. */
    private static final String MANAGE = "hasAuthority('BENEFITS_MANAGE')";
    private final BenefitsService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyBenefitsResponse mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PutMapping("/mine/pension")
    public PensionAccountResponse updateMyPension(@Valid @RequestBody MyPensionRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateMyPension(r, p.getUser());
    }

    // ---- HR / Finance ----

    @GetMapping("/settings") @PreAuthorize(MANAGE)
    public SettingsResponse settings() { return service.settings(); }

    @PutMapping("/settings") @PreAuthorize(MANAGE)
    public SettingsResponse updateSettings(@Valid @RequestBody SettingsRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateSettings(r, p.getUser());
    }

    @GetMapping("/pension/accounts") @PreAuthorize(MANAGE)
    public List<PensionAccountResponse> accounts() { return service.pensionAccounts(); }

    @PutMapping("/pension/accounts/{staffProfileId}") @PreAuthorize(MANAGE)
    public PensionAccountResponse saveAccount(@PathVariable Long staffProfileId, @Valid @RequestBody PensionAccountRequest r,
                                              @AuthenticationPrincipal UserPrincipal p) {
        return service.saveAccount(staffProfileId, r, p.getUser());
    }

    @GetMapping("/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public MyBenefitsResponse forStaff(@PathVariable Long staffProfileId) { return service.forStaff(staffProfileId); }

    @GetMapping("/pension/remittance") @PreAuthorize(MANAGE)
    public RemittanceResponse remittance(@RequestParam String period) {
        return service.remittance(period);
    }

    @GetMapping("/gratuity/{staffProfileId}") @PreAuthorize(MANAGE)
    public GratuityResponse gratuity(@PathVariable Long staffProfileId,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.gratuity(staffProfileId, asOf);
    }

    @GetMapping("/plans") @PreAuthorize(MANAGE)
    public List<PlanResponse> plans() { return service.listPlans(); }

    @PostMapping("/plans") @PreAuthorize(MANAGE)
    public PlanResponse createPlan(@Valid @RequestBody PlanRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.createPlan(r, p.getUser());
    }

    @PutMapping("/plans/{id}") @PreAuthorize(MANAGE)
    public PlanResponse updatePlan(@PathVariable Long id, @Valid @RequestBody PlanRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.updatePlan(id, r, p.getUser());
    }

    @GetMapping("/plans/{id}/members") @PreAuthorize(MANAGE)
    public List<EnrollmentResponse> members(@PathVariable Long id) { return service.members(id); }

    @PostMapping("/plans/{id}/enroll") @PreAuthorize(MANAGE)
    public EnrollmentResponse enroll(@PathVariable Long id, @Valid @RequestBody EnrollRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.enroll(id, r, p.getUser());
    }

    @PostMapping("/enrollments/{id}/end") @PreAuthorize(MANAGE)
    public EnrollmentResponse end(@PathVariable Long id, @Valid @RequestBody EndEnrollmentRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.endEnrollment(id, r, p.getUser());
    }
}
