package com.uniservice.engagements.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.engagements.dto.EngagementDtos.*;
import com.uniservice.engagements.service.EngagementPayService;
import com.uniservice.engagements.service.EngagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Casual & contract staff: HR's engagement register, pay schedule and reports, and the unit head's view. */
@RestController
@RequestMapping("/api/engagements")
@RequiredArgsConstructor
public class EngagementController {

    private static final String MANAGE = "hasAuthority('ENGAGEMENT_MANAGE') and @hrStepUp.verified(authentication)";

    private final EngagementService service;
    private final EngagementPayService pay;

    // ---- unit head ----

    @GetMapping("/unit")
    public List<EngagementResponse> unit(@AuthenticationPrincipal UserPrincipal p) { return service.forHead(p.getUser()); }

    @PostMapping("/unit/{id}/recommend")
    public EngagementResponse recommend(@PathVariable Long id, @Valid @RequestBody RecommendInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.recommend(id, body, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/manage/options") @PreAuthorize(MANAGE)
    public Options options() { return service.options(); }

    @GetMapping("/manage") @PreAuthorize(MANAGE)
    public List<EngagementResponse> list(@RequestParam(required = false) String state, @RequestParam(required = false) Long unitId) {
        return service.list(state, unitId);
    }

    @GetMapping("/manage/{id}") @PreAuthorize(MANAGE)
    public EngagementResponse get(@PathVariable Long id) { return service.get(id); }

    @GetMapping("/manage/staff/{staffProfileId}") @PreAuthorize(MANAGE)
    public List<EngagementResponse> forStaff(@PathVariable Long staffProfileId) { return service.forStaff(staffProfileId); }

    @PostMapping("/manage") @PreAuthorize(MANAGE)
    public EngagementResponse create(@Valid @RequestBody EngagementInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/manage/{id}") @PreAuthorize(MANAGE)
    public EngagementResponse update(@PathVariable Long id, @Valid @RequestBody EngagementInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/manage/{id}/renew") @PreAuthorize(MANAGE)
    public EngagementResponse renew(@PathVariable Long id, @Valid @RequestBody RenewInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.renew(id, body, p.getUser());
    }

    @PostMapping("/manage/{id}/let-expire") @PreAuthorize(MANAGE)
    public EngagementResponse letExpire(@PathVariable Long id, @Valid @RequestBody(required = false) LetExpireInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.letExpire(id, body, p.getUser());
    }

    @PostMapping("/manage/{id}/reopen") @PreAuthorize(MANAGE)
    public EngagementResponse reopen(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.reopenDecision(id, p.getUser());
    }

    // ---- days worked and pay schedule ----

    @PutMapping("/manage/work") @PreAuthorize(MANAGE)
    public ScheduleRow saveWork(@Valid @RequestBody WorkInput body, @AuthenticationPrincipal UserPrincipal p) {
        return pay.saveWork(body, p.getUser());
    }

    @DeleteMapping("/manage/work/{engagementId}/{period}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> clearWork(@PathVariable Long engagementId, @PathVariable String period) {
        pay.clearWork(engagementId, period);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/manage/schedule") @PreAuthorize(MANAGE)
    public Schedule schedule(@RequestParam String period) { return pay.schedule(period); }

    @GetMapping("/manage/schedule.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> scheduleCsv(@RequestParam String period) {
        byte[] body = pay.scheduleCsv(period);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("engagement-pay-" + period.replaceAll("[^0-9-]", "") + ".csv").build().toString())
                .body(body);
    }

    @GetMapping("/manage/reports") @PreAuthorize(MANAGE)
    public Report report(@RequestParam(required = false) String period) { return pay.report(period); }
}
