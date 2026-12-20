package com.uniservice.training.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.training.dto.TrainingDtos.*;
import com.uniservice.training.entity.ProgramStatus;
import com.uniservice.training.service.TrainingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/training")
@RequiredArgsConstructor
public class TrainingController {
    private static final String MANAGE = "hasAuthority('TRAINING_MANAGE') and @hrStepUp.verified(authentication)";
    private final TrainingService service;

    // ---- staff ----

    @GetMapping("/programs/upcoming")
    public List<ProgramResponse> upcoming() { return service.upcoming(); }

    @PostMapping("/programs/{id}/request")
    public EnrollmentResponse request(@PathVariable Long id, @Valid @RequestBody EnrollmentRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.request(id, r, p.getUser());
    }

    @GetMapping("/mine")
    public List<EnrollmentResponse> mine(@AuthenticationPrincipal UserPrincipal p) { return service.mine(p.getUser()); }

    @PostMapping("/mine/{id}/withdraw")
    public EnrollmentResponse withdraw(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.withdraw(id, p.getUser());
    }

    @PostMapping("/mine/{id}/feedback")
    public EnrollmentResponse feedback(@PathVariable Long id, @Valid @RequestBody FeedbackRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.feedback(id, r, p.getUser());
    }

    // ---- HR ----

    @GetMapping("/programs") @PreAuthorize(MANAGE)
    public List<ProgramResponse> list(@RequestParam(required = false) ProgramStatus status) { return service.listPrograms(status); }

    @PostMapping("/programs") @PreAuthorize(MANAGE)
    public ProgramResponse create(@Valid @RequestBody ProgramRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.createProgram(r, p.getUser());
    }

    @PutMapping("/programs/{id}") @PreAuthorize(MANAGE)
    public ProgramResponse update(@PathVariable Long id, @Valid @RequestBody ProgramRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.updateProgram(id, r, p.getUser());
    }

    @PostMapping("/programs/{id}/cancel") @PreAuthorize(MANAGE)
    public ProgramResponse cancel(@PathVariable Long id, @Valid @RequestBody ReviewRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.cancelProgram(id, r, p.getUser());
    }

    @PostMapping("/programs/{id}/complete") @PreAuthorize(MANAGE)
    public ProgramResponse complete(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.completeProgram(id, p.getUser());
    }

    @GetMapping("/programs/{id}/participants") @PreAuthorize(MANAGE)
    public List<EnrollmentResponse> participants(@PathVariable Long id) { return service.participants(id); }

    @PostMapping("/programs/{id}/nominate") @PreAuthorize(MANAGE)
    public List<EnrollmentResponse> nominate(@PathVariable Long id, @Valid @RequestBody NominateRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.nominate(id, r, p.getUser());
    }

    @PostMapping("/enrollments/{id}/approve") @PreAuthorize(MANAGE)
    public EnrollmentResponse approve(@PathVariable Long id, @Valid @RequestBody ReviewRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.approve(id, r, p.getUser());
    }

    @PostMapping("/enrollments/{id}/reject") @PreAuthorize(MANAGE)
    public EnrollmentResponse reject(@PathVariable Long id, @Valid @RequestBody ReviewRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, r, p.getUser());
    }

    @PostMapping("/enrollments/{id}/attendance") @PreAuthorize(MANAGE)
    public EnrollmentResponse attendance(@PathVariable Long id, @Valid @RequestBody AttendanceRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.recordAttendance(id, r, p.getUser());
    }

    @GetMapping("/staff/{staffProfileId}/history") @PreAuthorize(MANAGE)
    public TrainingHistoryResponse history(@PathVariable Long staffProfileId) { return service.history(staffProfileId); }
}
