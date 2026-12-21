package com.uniservice.awards.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.awards.dto.AwardDtos.*;
import com.uniservice.awards.service.LongServiceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/long-service")
@RequiredArgsConstructor
public class LongServiceController {

    private static final String MANAGE = "hasAuthority('AWARD_MANAGE') and @hrStepUp.verified(authentication)";

    private final LongServiceService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyService mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/awards/{id}/certificate")
    public ResponseEntity<byte[]> myCertificate(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return pdf(service.certificate(id, p.getUser(), false));
    }

    // ---- HR ----

    @GetMapping("/milestones") @PreAuthorize(MANAGE)
    public Milestones milestones() { return service.milestones(); }

    @PutMapping("/milestones") @PreAuthorize(MANAGE)
    public Milestones updateMilestones(@Valid @RequestBody UpdateMilestones body) { return service.updateMilestones(body.years()); }

    @GetMapping("/due") @PreAuthorize(MANAGE)
    public List<DueMilestone> due(@RequestParam(required = false) Integer year) {
        return service.due(year == null ? service.currentYear() : year);
    }

    @GetMapping("/upcoming") @PreAuthorize(MANAGE)
    public List<Anniversary> upcoming() { return service.upcoming(); }

    @GetMapping("/staff") @PreAuthorize(MANAGE)
    public List<StaffOption> staff() { return service.staffOptions(); }

    @GetMapping("/awards") @PreAuthorize(MANAGE)
    public List<AwardResponse> awards(@RequestParam(required = false) Integer year) { return service.list(year); }

    @PostMapping("/awards") @PreAuthorize(MANAGE)
    public AwardResponse record(@Valid @RequestBody RecordRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.record(body, p.getUser());
    }

    @DeleteMapping("/awards/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/awards/{id}/certificate") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> certificate(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return pdf(service.certificate(id, p.getUser(), true));
    }

    private static ResponseEntity<byte[]> pdf(LongServiceService.NamedPdf pdf) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf.bytes());
    }
}
