package com.uniservice.medical.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.medical.dto.HealthInsuranceDtos.*;
import com.uniservice.medical.service.HealthInsuranceService;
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

@RestController
@RequestMapping("/api/health-insurance")
@RequiredArgsConstructor
public class HealthInsuranceController {

    private static final String MANAGE = "hasAuthority('HEALTH_INSURANCE_MANAGE') and @hrStepUp.verified(authentication)";

    private final HealthInsuranceService service;

    // ---- staff ----

    @GetMapping("/mine")
    public MyInsurance mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/enrol")
    public EnrolmentView enrol(@Valid @RequestBody Enrol body, @AuthenticationPrincipal UserPrincipal p) {
        return service.enrol(p.getUser(), body);
    }

    @PostMapping("/mine/provider-changes")
    public ProviderChangeResponse changeProvider(@Valid @RequestBody ProviderChangeInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.requestProviderChange(p.getUser(), body);
    }

    @PostMapping("/mine/provider-changes/{id}/cancel")
    public ProviderChangeResponse cancelChange(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelProviderChange(p.getUser(), id);
    }

    // ---- HR: schemes and providers ----

    @GetMapping("/schemes") @PreAuthorize(MANAGE)
    public List<SchemeResponse> schemes() { return service.schemes(); }

    @PostMapping("/schemes") @PreAuthorize(MANAGE)
    public SchemeResponse createScheme(@Valid @RequestBody SaveScheme body) { return service.saveScheme(null, body); }

    @PutMapping("/schemes/{id}") @PreAuthorize(MANAGE)
    public SchemeResponse updateScheme(@PathVariable Long id, @Valid @RequestBody SaveScheme body) { return service.saveScheme(id, body); }

    @GetMapping("/providers") @PreAuthorize(MANAGE)
    public List<ProviderResponse> providers() { return service.providers(); }

    @PostMapping("/providers") @PreAuthorize(MANAGE)
    public ProviderResponse createProvider(@Valid @RequestBody SaveProvider body) { return service.saveProvider(null, body); }

    @PutMapping("/providers/{id}") @PreAuthorize(MANAGE)
    public ProviderResponse updateProvider(@PathVariable Long id, @Valid @RequestBody SaveProvider body) {
        return service.saveProvider(id, body);
    }

    // ---- HR: enrolments ----

    @GetMapping("/enrolments") @PreAuthorize(MANAGE)
    public List<EnrolmentView> enrolments() { return service.enrolments(); }

    @PostMapping("/enrolments") @PreAuthorize(MANAGE)
    public EnrolmentView adminEnrol(@Valid @RequestBody AdminEnrol body, @AuthenticationPrincipal UserPrincipal p) {
        return service.adminEnrol(body, p.getUser());
    }

    @PutMapping("/enrolments/{id}/cards") @PreAuthorize(MANAGE)
    public EnrolmentView recordCards(@PathVariable Long id, @Valid @RequestBody RecordCards body) {
        return service.recordCards(id, body);
    }

    @PostMapping("/enrolments/{id}/end") @PreAuthorize(MANAGE)
    public EnrolmentView end(@PathVariable Long id, @Valid @RequestBody EndEnrolment body) { return service.endEnrolment(id, body); }

    @GetMapping("/provider-changes") @PreAuthorize(MANAGE)
    public List<ProviderChangeResponse> providerChanges() { return service.pendingProviderChanges(); }

    @PostMapping("/provider-changes/{id}/approve") @PreAuthorize(MANAGE)
    public ProviderChangeResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) Decision body,
                                          @AuthenticationPrincipal UserPrincipal p) {
        return service.decideProviderChange(id, true, body == null ? null : body.comment(), p.getUser());
    }

    @PostMapping("/provider-changes/{id}/decline") @PreAuthorize(MANAGE)
    public ProviderChangeResponse decline(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.decideProviderChange(id, false, body.comment(), p.getUser());
    }

    // ---- reports ----

    @GetMapping("/reports/summary") @PreAuthorize(MANAGE)
    public Summary summary() { return service.summary(); }

    @GetMapping("/reports/not-enrolled") @PreAuthorize(MANAGE)
    public List<NotEnrolled> notEnrolled() { return service.notEnrolled(); }

    @GetMapping("/reports/conflicts") @PreAuthorize(MANAGE)
    public List<DeductionConflict> conflicts() { return service.currentConflicts(); }

    @GetMapping("/reports/premiums") @PreAuthorize(MANAGE)
    public PremiumSchedule premiums(@RequestParam String period, @RequestParam(required = false) Long schemeId) {
        return service.premiumSchedule(period, schemeId);
    }

    @GetMapping("/reports/premiums.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> premiumsCsv(@RequestParam String period, @RequestParam(required = false) Long schemeId) {
        byte[] body = service.premiumScheduleCsv(period, schemeId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("health-insurance-premiums-" + period + ".csv").build().toString())
                .body(body);
    }
}
