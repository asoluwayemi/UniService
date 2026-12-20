package com.uniservice.tenure.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.tenure.dto.TenureDtos.*;
import com.uniservice.tenure.service.TenureService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tenure")
@RequiredArgsConstructor
public class TenureController {

    private static final String READ = "hasAuthority('STAFF_READ') and @hrStepUp.verified(authentication)";
    private static final String WRITE = "hasAuthority('STAFF_WRITE') and @hrStepUp.verified(authentication)";

    private final TenureService service;

    @GetMapping("/mine")
    public TenureSummary mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/overview") @PreAuthorize(READ)
    public TenureOverview overview(@RequestParam(defaultValue = "12") int months) { return service.overview(months); }

    @GetMapping("/staff/{id}") @PreAuthorize(READ)
    public TenureSummary forStaff(@PathVariable Long id) { return service.forStaff(id); }

    @PostMapping("/staff/{id}/probation") @PreAuthorize(WRITE)
    public TenureSummary setProbation(@PathVariable Long id, @Valid @RequestBody NewDateRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.setProbation(id, body, p.getUser());
    }

    @PostMapping("/staff/{id}/extend-probation") @PreAuthorize(WRITE)
    public TenureSummary extendProbation(@PathVariable Long id, @Valid @RequestBody NewDateRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.extendProbation(id, body, p.getUser());
    }

    @PostMapping("/staff/{id}/confirm") @PreAuthorize(WRITE)
    public TenureSummary confirm(@PathVariable Long id, @Valid @RequestBody ConfirmRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.confirm(id, body, p.getUser());
    }

    @PostMapping("/staff/{id}/renew-contract") @PreAuthorize(WRITE)
    public TenureSummary renewContract(@PathVariable Long id, @Valid @RequestBody NewDateRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.renewContract(id, body, p.getUser());
    }
}
