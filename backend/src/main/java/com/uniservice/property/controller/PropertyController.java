package com.uniservice.property.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.property.dto.PropertyDtos.*;
import com.uniservice.property.service.PropertyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/property")
@RequiredArgsConstructor
public class PropertyController {

    private static final String MANAGE = "hasAuthority('PROPERTY_MANAGE') and @hrStepUp.verified(authentication)";

    private final PropertyService service;

    // ---- staff ----

    @GetMapping("/mine")
    public List<AssignmentResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    // ---- HR ----

    @GetMapping("/options") @PreAuthorize(MANAGE)
    public Options options() { return service.options(); }

    @GetMapping("/items") @PreAuthorize(MANAGE)
    public List<ItemResponse> list() { return service.list(); }

    @GetMapping("/items/{id}") @PreAuthorize(MANAGE)
    public ItemResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/items") @PreAuthorize(MANAGE)
    public ItemResponse create(@Valid @RequestBody ItemRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/items/{id}") @PreAuthorize(MANAGE)
    public ItemResponse update(@PathVariable Long id, @Valid @RequestBody ItemRequest body,
                               @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @DeleteMapping("/items/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/items/{id}/issue") @PreAuthorize(MANAGE)
    public AssignmentResponse issue(@PathVariable Long id, @Valid @RequestBody IssueRequest body,
                                    @AuthenticationPrincipal UserPrincipal p) {
        return service.issue(id, body, p.getUser());
    }

    @PostMapping("/items/{id}/return") @PreAuthorize(MANAGE)
    public AssignmentResponse recordReturn(@PathVariable Long id, @Valid @RequestBody ReturnRequest body,
                                           @AuthenticationPrincipal UserPrincipal p) {
        return service.recordReturn(id, body, p.getUser());
    }

    @GetMapping("/items/{id}/history") @PreAuthorize(MANAGE)
    public List<AssignmentResponse> itemHistory(@PathVariable Long id) { return service.itemHistory(id); }

    @GetMapping("/staff/{staffProfileId}/history") @PreAuthorize(MANAGE)
    public List<AssignmentResponse> staffHistory(@PathVariable Long staffProfileId) {
        return service.staffHistory(staffProfileId);
    }
}
