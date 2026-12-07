package com.uniservice.separation.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.separation.dto.SeparationDtos.*;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.service.SeparationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/separations")
@RequiredArgsConstructor
public class SeparationController {
    private static final String MANAGE = "hasAuthority('SEPARATION_MANAGE') and @hrStepUp.verified(authentication)";
    private final SeparationService service;

    // ---- staff ----

    @PostMapping("/mine")
    public SeparationResponse submit(@Valid @RequestBody SubmitSeparationRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.submitMine(r, p.getUser());
    }

    @GetMapping("/mine")
    public List<SeparationResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/{id}/withdraw")
    public SeparationResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    @GetMapping("/mine/{id}/clearance")
    public List<ClearanceTaskResponse> myClearance(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.myClearance(id, p.getUser());
    }

    // ---- HR ----

    @GetMapping @PreAuthorize(MANAGE)
    public List<SeparationResponse> list(@RequestParam(required = false) SeparationStatus status) { return service.list(status); }

    @PostMapping("/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public SeparationResponse initiate(@PathVariable Long staffProfileId, @Valid @RequestBody SubmitSeparationRequest r,
                                       @AuthenticationPrincipal UserPrincipal p) {
        return service.initiate(staffProfileId, r, p.getUser());
    }

    @PostMapping("/{id}/approve") @PreAuthorize(MANAGE)
    public SeparationResponse approve(@PathVariable Long id, @Valid @RequestBody ReviewRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, r, p.getUser());
    }

    @PostMapping("/{id}/reject") @PreAuthorize(MANAGE)
    public SeparationResponse reject(@PathVariable Long id, @Valid @RequestBody ReviewRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, r, p.getUser());
    }

    @GetMapping("/{id}/clearance") @PreAuthorize(MANAGE)
    public List<ClearanceTaskResponse> clearance(@PathVariable Long id) { return service.clearance(id); }

    @PostMapping("/clearance/{taskId}/clear") @PreAuthorize(MANAGE)
    public ClearanceTaskResponse clear(@PathVariable Long taskId, @Valid @RequestBody ClearanceUpdateRequest r,
                                       @AuthenticationPrincipal UserPrincipal p) {
        return service.clear(taskId, r, p.getUser());
    }

    @PostMapping("/clearance/{taskId}/reopen") @PreAuthorize(MANAGE)
    public ClearanceTaskResponse reopen(@PathVariable Long taskId, @AuthenticationPrincipal UserPrincipal p) {
        return service.reopen(taskId, p.getUser());
    }

    @PostMapping("/{id}/complete") @PreAuthorize(MANAGE)
    public SeparationResponse complete(@PathVariable Long id, @Valid @RequestBody CompleteSeparationRequest r,
                                       @AuthenticationPrincipal UserPrincipal p) {
        return service.complete(id, r, p.getUser());
    }
}
