package com.uniservice.feedback360.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.feedback360.dto.FeedbackDtos.*;
import com.uniservice.feedback360.service.FeedbackService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/feedback360")
@RequiredArgsConstructor
public class FeedbackController {

    private static final String MANAGE = "hasAuthority('FEEDBACK360_MANAGE') and @hrStepUp.verified(authentication)";

    private final FeedbackService service;

    // ---- subject ----

    @GetMapping("/mine")
    public List<ParticipantResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PutMapping("/mine/{id}/nominations")
    public ParticipantResponse nominate(@PathVariable Long id, @Valid @RequestBody NominationsInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.saveNominations(id, body, p.getUser());
    }

    @PostMapping("/mine/{id}/submit")
    public ParticipantResponse submit(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.submitNominations(id, p.getUser());
    }

    // ---- supervisor ----

    @GetMapping("/approvals")
    public List<ParticipantResponse> approvals(@AuthenticationPrincipal UserPrincipal p) { return service.approvals(p.getUser()); }

    @PostMapping("/approvals/{id}")
    public ParticipantResponse decide(@PathVariable Long id, @Valid @RequestBody ApprovalInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.decide(id, body, p.getUser());
    }

    // ---- raters ----

    @GetMapping("/requests")
    public List<RatingRequest> requests(@AuthenticationPrincipal UserPrincipal p) { return service.requests(p.getUser()); }

    @PostMapping("/requests/{raterId}/answer")
    public ResponseEntity<Void> answer(@PathVariable Long raterId, @Valid @RequestBody AnswersInput body, @AuthenticationPrincipal UserPrincipal p) {
        service.answer(raterId, body, p.getUser());
        return ResponseEntity.noContent().build();
    }

    // ---- reports ----

    @GetMapping("/participants/{id}/report")
    public Report report(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.report(id, p.getUser(), false);
    }

    @PostMapping("/participants/{id}/attach")
    public ParticipantResponse attach(@PathVariable Long id, @Valid @RequestBody AttachInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.attachToAppraisal(id, body.year(), p.getUser());
    }

    @GetMapping("/appraisal/{formId}")
    public List<Report> forAppraisal(@PathVariable Long formId, @AuthenticationPrincipal UserPrincipal p) {
        return service.forAppraisal(formId, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/manage/default-questions") @PreAuthorize(MANAGE)
    public List<String> defaultQuestions() { return FeedbackService.DEFAULT_QUESTIONS; }

    @GetMapping("/manage/rounds") @PreAuthorize(MANAGE)
    public List<RoundResponse> rounds() { return service.listRounds(); }

    @PostMapping("/manage/rounds") @PreAuthorize(MANAGE)
    public RoundDetail create(@Valid @RequestBody RoundInput body) { return service.createRound(body); }

    @GetMapping("/manage/rounds/{id}") @PreAuthorize(MANAGE)
    public RoundDetail round(@PathVariable Long id) { return service.round(id); }

    @PostMapping("/manage/rounds/{id}/close") @PreAuthorize(MANAGE)
    public RoundDetail close(@PathVariable Long id) { return service.closeRound(id); }

    @GetMapping("/manage/participants/{id}/report") @PreAuthorize(MANAGE)
    public Report hrReport(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.report(id, p.getUser(), true);
    }
}
