package com.uniservice.overtime.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.overtime.dto.OvertimeDtos.*;
import com.uniservice.overtime.entity.OvertimeStatus;
import com.uniservice.overtime.service.OvertimeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/overtime")
@RequiredArgsConstructor
public class OvertimeController {

    private static final String MANAGE = "hasAuthority('PAYROLL_MANAGE') and @hrStepUp.verified(authentication)";

    private final OvertimeService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyOvertime mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine")
    public ClaimResponse claim(@Valid @RequestBody ClaimRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PostMapping("/mine/{id}/withdraw")
    public ClaimResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    // ---- head of unit ----

    @GetMapping("/approvals")
    public List<ClaimResponse> approvals(@AuthenticationPrincipal UserPrincipal p) { return service.awaitingDecision(p.getUser()); }

    @PostMapping("/{id}/approve")
    public ClaimResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) DecisionRequest body,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, body, p.getUser());
    }

    @PostMapping("/{id}/reject")
    public ClaimResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, body, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/claims") @PreAuthorize(MANAGE)
    public List<ClaimResponse> claims(@RequestParam(required = false) OvertimeStatus status,
                                      @RequestParam(required = false) String period) {
        return service.list(status, period);
    }

    @GetMapping("/settings") @PreAuthorize(MANAGE)
    public Settings settings() { return service.getSettings(); }

    @PutMapping("/settings") @PreAuthorize(MANAGE)
    public Settings saveSettings(@Valid @RequestBody SettingsRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateSettings(body, p.getUser());
    }

    @GetMapping("/totals") @PreAuthorize(MANAGE)
    public MonthlyTotals totals(@RequestParam String period) { return service.totals(period); }
}
