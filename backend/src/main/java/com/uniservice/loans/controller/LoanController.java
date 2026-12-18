package com.uniservice.loans.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.loans.dto.LoanDtos.*;
import com.uniservice.loans.entity.LoanStatus;
import com.uniservice.loans.service.LoanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/loans")
@RequiredArgsConstructor
public class LoanController {

    private static final String MANAGE = "hasAuthority('PAYROLL_MANAGE')";

    private final LoanService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyLoans mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine")
    public LoanResponse apply(@Valid @RequestBody ApplyRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.apply(body, p.getUser());
    }

    @PostMapping("/mine/{id}/cancel")
    public LoanResponse cancel(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancel(id, p.getUser());
    }

    // ---- finance ----

    @GetMapping @PreAuthorize(MANAGE)
    public List<LoanResponse> list(@RequestParam(required = false) List<LoanStatus> status) { return service.list(status); }

    @GetMapping("/{id}/limits") @PreAuthorize(MANAGE)
    public Limits limits(@PathVariable Long id) { return service.limitsFor(id); }

    @PostMapping("/{id}/approve") @PreAuthorize(MANAGE)
    public LoanResponse approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, body, p.getUser());
    }

    @PostMapping("/{id}/reject") @PreAuthorize(MANAGE)
    public LoanResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, body, p.getUser());
    }

    @PostMapping("/{id}/payments") @PreAuthorize(MANAGE)
    public LoanResponse payment(@PathVariable Long id, @Valid @RequestBody PaymentRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordPayment(id, body, p.getUser());
    }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.payrollStaff(); }

    @GetMapping("/deductions") @PreAuthorize(MANAGE)
    public List<DeductionResponse> deductions() { return service.listDeductions(); }

    @PostMapping("/deductions") @PreAuthorize(MANAGE)
    public DeductionResponse addDeduction(@Valid @RequestBody DeductionRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.addDeduction(body, p.getUser());
    }

    @PostMapping("/deductions/{id}/stop") @PreAuthorize(MANAGE)
    public DeductionResponse stop(@PathVariable Long id, @Valid @RequestBody StopRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.stopDeduction(id, body, p.getUser());
    }
}
