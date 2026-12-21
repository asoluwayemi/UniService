package com.uniservice.surveys.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.surveys.dto.SurveyDtos.*;
import com.uniservice.surveys.service.SurveyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/surveys")
@RequiredArgsConstructor
public class SurveyController {

    private static final String MANAGE = "hasAuthority('SURVEY_MANAGE') and @hrStepUp.verified(authentication)";

    private final SurveyService service;

    // ---- anyone signed in ----

    @GetMapping("/mine")
    public List<MySurvey> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/{id}")
    public SurveyForm form(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.form(id, p.getUser());
    }

    @PostMapping("/mine/{id}/respond")
    public MySurvey respond(@PathVariable Long id, @Valid @RequestBody ResponseRequest body,
                            @AuthenticationPrincipal UserPrincipal p) {
        return service.respond(id, body, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @GetMapping @PreAuthorize(MANAGE)
    public List<ManagedSurvey> list() { return service.list(); }

    @PostMapping @PreAuthorize(MANAGE)
    public ManagedSurvey create(@Valid @RequestBody SurveyRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/{id}") @PreAuthorize(MANAGE)
    public ManagedSurvey update(@PathVariable Long id, @Valid @RequestBody SurveyRequest body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/{id}/publish") @PreAuthorize(MANAGE)
    public ManagedSurvey publish(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.publish(id, p.getUser());
    }

    @PostMapping("/{id}/close") @PreAuthorize(MANAGE)
    public ManagedSurvey close(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.close(id, p.getUser());
    }

    @DeleteMapping("/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/results") @PreAuthorize(MANAGE)
    public Results results(@PathVariable Long id) { return service.results(id); }

    @GetMapping("/{id}/results.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> resultsCsv(@PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"survey-" + id + "-results.csv\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(service.resultsCsv(id));
    }
}
