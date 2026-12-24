package com.uniservice.exitinterviews.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.exitinterviews.dto.ExitInterviewDtos.*;
import com.uniservice.exitinterviews.entity.ExitInterviewStatus;
import com.uniservice.exitinterviews.service.ExitInterviewService;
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
@RequestMapping("/api/exit-interviews")
@RequiredArgsConstructor
public class ExitInterviewController {

    private static final String VIEW = "hasAuthority('EXIT_INTERVIEW_VIEW') and @hrStepUp.verified(authentication)";

    private final ExitInterviewService service;

    // ---- the leaver ----

    @GetMapping("/reasons")
    public List<ReasonOption> reasons() { return service.reasons(); }

    @GetMapping("/mine")
    public List<MyExitInterview> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/{id}")
    public MyExitInterview submit(@PathVariable Long id, @Valid @RequestBody QuestionnaireRequest body,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(id, body, p.getUser());
    }

    // ---- HR with EXIT_INTERVIEW_VIEW ----

    @GetMapping @PreAuthorize(VIEW)
    public List<InterviewSummary> list(@RequestParam(required = false) ExitInterviewStatus status) {
        return service.list(status);
    }

    @GetMapping("/{id}") @PreAuthorize(VIEW)
    public InterviewDetail detail(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.detail(id, p.getUser());
    }

    @PutMapping("/{id}/in-person") @PreAuthorize(VIEW)
    public InterviewDetail recordInPerson(@PathVariable Long id, @Valid @RequestBody InPersonRequest body,
                                          @AuthenticationPrincipal UserPrincipal p) {
        return service.recordInPerson(id, body, p.getUser());
    }

    @GetMapping("/trends") @PreAuthorize(VIEW)
    public Trends trends(@RequestParam(defaultValue = "UNIT") GroupBy groupBy,
                         @RequestParam(required = false) Integer year) {
        return service.trends(groupBy, year);
    }

    @GetMapping("/trends.csv") @PreAuthorize(VIEW)
    public ResponseEntity<byte[]> trendsCsv(@RequestParam(defaultValue = "UNIT") GroupBy groupBy,
                                            @RequestParam(required = false) Integer year) {
        String name = "exit-interview-trends-" + groupBy.name().toLowerCase() + (year == null ? "" : "-" + year) + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(service.trendsCsv(groupBy, year));
    }
}
