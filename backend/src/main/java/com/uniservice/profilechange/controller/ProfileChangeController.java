package com.uniservice.profilechange.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.profilechange.dto.ProfileChangeDtos.*;
import com.uniservice.profilechange.service.ProfileChangeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/profile-changes")
@RequiredArgsConstructor
public class ProfileChangeController {

    private static final String REVIEW = "hasAuthority('STAFF_WRITE') and @hrStepUp.verified(authentication)";

    private final ProfileChangeService service;

    // staff self-service

    @GetMapping("/mine")
    public List<ChangeRequestResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping
    public ChangeRequestResponse create(@Valid @RequestBody CreateChangeRequest request, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(p.getUser(), request);
    }

    @PostMapping("/{id}/withdraw")
    public ChangeRequestResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    // HR review

    @GetMapping @PreAuthorize(REVIEW)
    public List<ChangeRequestResponse> list(@RequestParam(defaultValue = "true") boolean pending) { return service.list(pending); }

    @GetMapping("/staff/{staffProfileId}") @PreAuthorize(REVIEW)
    public List<ChangeRequestResponse> forStaff(@PathVariable Long staffProfileId) { return service.forStaff(staffProfileId); }

    @PostMapping("/{id}/approve") @PreAuthorize(REVIEW)
    public ChangeRequestResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest body,
                                         @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, p.getUser(), body == null ? null : body.comment());
    }

    @PostMapping("/{id}/reject") @PreAuthorize(REVIEW)
    public ChangeRequestResponse reject(@PathVariable Long id, @Valid @RequestBody ReviewRequest body,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, p.getUser(), body.comment());
    }
}
