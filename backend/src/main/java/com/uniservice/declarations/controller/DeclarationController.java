package com.uniservice.declarations.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.declarations.dto.DeclarationDtos.*;
import com.uniservice.declarations.service.DeclarationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/declarations")
@RequiredArgsConstructor
public class DeclarationController {

    /** Compliance staff only, after the two-factor step-up. */
    private static final String REVIEW = "hasAuthority('DECLARATION_REVIEW') and @hrStepUp.verified(authentication)";

    private final DeclarationService service;

    // ---- staff: my own declarations ----

    @GetMapping("/mine")
    public List<MyPeriod> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/{periodId}")
    public MyDeclaration myDeclaration(@PathVariable Long periodId, @AuthenticationPrincipal UserPrincipal p) {
        return service.myDeclaration(periodId, p.getUser());
    }

    @PutMapping("/mine/{periodId}/draft")
    public MyDeclaration saveDraft(@PathVariable Long periodId, @Valid @RequestBody SaveDraft body,
                                   @AuthenticationPrincipal UserPrincipal p) {
        return service.saveDraft(periodId, body, p.getUser());
    }

    @DeleteMapping("/mine/{periodId}/draft")
    public MyDeclaration discardDraft(@PathVariable Long periodId, @AuthenticationPrincipal UserPrincipal p) {
        return service.discardDraft(periodId, p.getUser());
    }

    @PostMapping("/mine/{periodId}/submit")
    public MyDeclaration submit(@PathVariable Long periodId, @Valid @RequestBody SubmitDeclaration body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(periodId, body, p.getUser());
    }

    @PostMapping("/mine/{periodId}/amend")
    public MyDeclaration amend(@PathVariable Long periodId, @AuthenticationPrincipal UserPrincipal p) {
        return service.amend(periodId, p.getUser());
    }

    // ---- compliance ----

    @GetMapping("/periods") @PreAuthorize(REVIEW)
    public List<ManagedPeriod> periods() { return service.list(); }

    @PostMapping("/periods") @PreAuthorize(REVIEW)
    public ManagedPeriod create(@Valid @RequestBody PeriodRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/periods/{id}") @PreAuthorize(REVIEW)
    public ManagedPeriod update(@PathVariable Long id, @Valid @RequestBody PeriodRequest body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/periods/{id}/open") @PreAuthorize(REVIEW)
    public ManagedPeriod open(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.open(id, p.getUser());
    }

    @PostMapping("/periods/{id}/close") @PreAuthorize(REVIEW)
    public ManagedPeriod close(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.close(id, p.getUser());
    }

    @DeleteMapping("/periods/{id}") @PreAuthorize(REVIEW)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/periods/{id}/compliance") @PreAuthorize(REVIEW)
    public Compliance compliance(@PathVariable Long id) { return service.compliance(id); }

    @GetMapping("/periods/{id}/compliance.csv") @PreAuthorize(REVIEW)
    public ResponseEntity<byte[]> complianceCsv(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p,
                                                HttpServletRequest request) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"declarations-" + id + "-compliance.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(service.complianceCsv(id, p.getUser(), request.getRemoteAddr()));
    }

    @GetMapping("/{id}") @PreAuthorize(REVIEW)
    public DeclarationView view(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p, HttpServletRequest request) {
        return service.view(id, p.getUser(), request.getRemoteAddr());
    }

    @PostMapping("/{id}/review") @PreAuthorize(REVIEW)
    public DeclarationView review(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest body,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.markReviewed(id, body, p.getUser());
    }

    @PostMapping("/{id}/flag") @PreAuthorize(REVIEW)
    public DeclarationView flag(@PathVariable Long id, @Valid @RequestBody FlagRequest body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.flag(id, body, p.getUser());
    }
}
