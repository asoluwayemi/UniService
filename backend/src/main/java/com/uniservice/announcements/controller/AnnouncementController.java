package com.uniservice.announcements.controller;

import com.uniservice.announcements.dto.AnnouncementDtos.*;
import com.uniservice.announcements.service.AnnouncementService;
import com.uniservice.auth.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private static final String MANAGE = "hasAuthority('ANNOUNCEMENT_MANAGE') and @hrStepUp.verified(authentication)";

    private final AnnouncementService service;

    // ---- anyone signed in ----

    @GetMapping("/feed")
    public Feed feed(@AuthenticationPrincipal UserPrincipal p) { return service.feed(p.getUser()); }

    @PostMapping("/feed/read")
    public Feed markAllRead(@AuthenticationPrincipal UserPrincipal p) { return service.markAllRead(p.getUser()); }

    @PostMapping("/feed/{id}/acknowledge")
    public Feed acknowledge(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.acknowledge(id, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @GetMapping @PreAuthorize(MANAGE)
    public List<ManagedAnnouncement> list() { return service.list(); }

    @PostMapping @PreAuthorize(MANAGE)
    public ManagedAnnouncement create(@Valid @RequestBody AnnouncementRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/{id}") @PreAuthorize(MANAGE)
    public ManagedAnnouncement update(@PathVariable Long id, @Valid @RequestBody AnnouncementRequest body,
                                      @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/{id}/publish") @PreAuthorize(MANAGE)
    public ManagedAnnouncement publish(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.publish(id, p.getUser());
    }

    @PostMapping("/{id}/withdraw") @PreAuthorize(MANAGE)
    public ManagedAnnouncement withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    @DeleteMapping("/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/report") @PreAuthorize(MANAGE)
    public Report report(@PathVariable Long id) { return service.report(id); }
}
