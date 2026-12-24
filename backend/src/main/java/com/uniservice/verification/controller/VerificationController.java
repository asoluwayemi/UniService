package com.uniservice.verification.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.verification.dto.VerificationDtos.*;
import com.uniservice.verification.service.VerificationService;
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
@RequestMapping("/api/verification")
@RequiredArgsConstructor
public class VerificationController {

    private static final String MANAGE = "hasAuthority('VERIFICATION_MANAGE') and @hrStepUp.verified(authentication)";

    private final VerificationService service;

    // ---- anyone signed in ----

    @GetMapping("/mine")
    public List<MyExercise> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @GetMapping("/mine/{id}")
    public VerificationForm form(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.form(id, p.getUser());
    }

    @PostMapping("/mine/{id}/submit")
    public MyExercise submit(@PathVariable Long id, @Valid @RequestBody SubmitRequest body,
                             @AuthenticationPrincipal UserPrincipal p) {
        return service.submit(id, body, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/units") @PreAuthorize(MANAGE)
    public List<UnitOption> units() { return service.units(); }

    @GetMapping("/exercises") @PreAuthorize(MANAGE)
    public List<ManagedExercise> list() { return service.list(); }

    @PostMapping("/exercises") @PreAuthorize(MANAGE)
    public ManagedExercise create(@Valid @RequestBody ExerciseRequest body, @AuthenticationPrincipal UserPrincipal p) {
        return service.create(body, p.getUser());
    }

    @PutMapping("/exercises/{id}") @PreAuthorize(MANAGE)
    public ManagedExercise update(@PathVariable Long id, @Valid @RequestBody ExerciseRequest body,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.update(id, body, p.getUser());
    }

    @PostMapping("/exercises/{id}/open") @PreAuthorize(MANAGE)
    public ManagedExercise open(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.open(id, p.getUser());
    }

    @PostMapping("/exercises/{id}/close") @PreAuthorize(MANAGE)
    public ManagedExercise close(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.close(id, p.getUser());
    }

    @DeleteMapping("/exercises/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/exercises/{id}/progress") @PreAuthorize(MANAGE)
    public Progress progress(@PathVariable Long id) { return service.progress(id); }

    @GetMapping("/exercises/{id}/unverified") @PreAuthorize(MANAGE)
    public List<SubmissionRow> unverified(@PathVariable Long id) { return service.unverified(id); }

    @PostMapping("/exercises/{id}/hold-salary") @PreAuthorize(MANAGE)
    public HoldResult holdSalary(@PathVariable Long id, @Valid @RequestBody HoldRequest body,
                                 @AuthenticationPrincipal UserPrincipal p) {
        return service.holdSalary(id, body, p.getUser());
    }

    @GetMapping("/exercises/{id}/results.csv") @PreAuthorize(MANAGE)
    public ResponseEntity<byte[]> resultsCsv(@PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"verification-" + id + "-results.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(service.resultsCsv(id));
    }

    @PostMapping("/submissions/{id}/query") @PreAuthorize(MANAGE)
    public SubmissionRow query(@PathVariable Long id, @Valid @RequestBody QueryRequest body,
                               @AuthenticationPrincipal UserPrincipal p) {
        return service.query(id, body, p.getUser());
    }

    @PostMapping("/submissions/{id}/accept") @PreAuthorize(MANAGE)
    public SubmissionRow accept(@PathVariable Long id, @Valid @RequestBody(required = false) AcceptRequest body,
                                @AuthenticationPrincipal UserPrincipal p) {
        return service.accept(id, body, p.getUser());
    }

    @GetMapping("/holds") @PreAuthorize(MANAGE)
    public List<ActiveHold> holds() { return service.listHolds(); }

    @PostMapping("/holds/{id}/lift") @PreAuthorize(MANAGE)
    public ResponseEntity<Void> lift(@PathVariable Long id, @Valid @RequestBody LiftRequest body,
                                     @AuthenticationPrincipal UserPrincipal p) {
        service.liftHold(id, body, p.getUser());
        return ResponseEntity.noContent().build();
    }
}
