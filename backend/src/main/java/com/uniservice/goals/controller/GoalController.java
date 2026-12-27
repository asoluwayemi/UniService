package com.uniservice.goals.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.goals.dto.GoalDtos.*;
import com.uniservice.goals.service.GoalService;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/goals")
@RequiredArgsConstructor
public class GoalController {

    private final GoalService service;
    private final FileStorageService storage;

    // ---- staff member ----

    @GetMapping("/mine")
    public PlanResponse mine(@RequestParam(required = false) Integer year, @AuthenticationPrincipal UserPrincipal p) {
        return service.mine(p.getUser(), year);
    }

    @GetMapping("/mine/years")
    public List<Integer> myYears(@AuthenticationPrincipal UserPrincipal p) { return service.myYears(p.getUser()); }

    @PutMapping("/mine/{id}")
    public PlanResponse save(@PathVariable Long id, @Valid @RequestBody PlanInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.saveDraft(id, body, p.getUser());
    }

    @PostMapping("/mine/{id}/submit")
    public PlanResponse submit(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(id, p.getUser());
    }

    @PostMapping(value = "/mine/{id}/goals/{goalId}/progress", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PlanResponse progress(@PathVariable Long id, @PathVariable Long goalId, @RequestParam int percent,
                                 @RequestParam String note, @RequestParam(required = false) MultipartFile file,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.recordProgress(id, goalId, percent, note, file, p.getUser());
    }

    // ---- supervisor ----

    @GetMapping("/team")
    public List<PlanResponse> team(@AuthenticationPrincipal UserPrincipal p) { return service.team(p.getUser()); }

    @PostMapping("/{id}/decide")
    public PlanResponse decide(@PathVariable Long id, @Valid @RequestBody Decision body, @AuthenticationPrincipal UserPrincipal p) {
        return service.decide(id, body, p.getUser());
    }

    @PostMapping("/{id}/goals/{goalId}/comment")
    public PlanResponse comment(@PathVariable Long id, @PathVariable Long goalId, @Valid @RequestBody NoteInput body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.comment(id, goalId, body.note(), p.getUser());
    }

    @PostMapping("/{id}/score")
    public PlanResponse score(@PathVariable Long id, @Valid @RequestBody ScoreInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.score(id, body, p.getUser());
    }

    @PostMapping("/{id}/carry-to-appraisal")
    public PlanResponse carry(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.carryIntoAppraisal(id, p.getUser());
    }

    // ---- either ----

    @PostMapping("/{id}/mid-year")
    public PlanResponse midYear(@PathVariable Long id, @Valid @RequestBody NoteInput body, @AuthenticationPrincipal UserPrincipal p) {
        return service.midYear(id, body.note(), p.getUser());
    }

    @GetMapping("/{id}")
    public PlanResponse get(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) { return service.get(id, p.getUser()); }

    @GetMapping("/{id}/updates/{updateId}/file")
    public ResponseEntity<Resource> evidence(@PathVariable Long id, @PathVariable Long updateId, @AuthenticationPrincipal UserPrincipal p) {
        StoredDocument doc = service.evidence(id, updateId, p.getUser());
        MediaType type = doc.getContentType() != null ? MediaType.parseMediaType(doc.getContentType()) : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.getOriginalFilename()).build().toString())
                .body(storage.loadAsResource(doc));
    }

    @GetMapping("/appraisal/{formId}")
    public AppraisalGoals forAppraisal(@PathVariable Long formId, @AuthenticationPrincipal UserPrincipal p) {
        return service.forAppraisal(formId, p.getUser());
    }
}
