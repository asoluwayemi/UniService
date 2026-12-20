package com.uniservice.recruitment.controller;

import com.uniservice.auth.security.UserPrincipal;
import com.uniservice.recruitment.dto.*;
import com.uniservice.recruitment.service.OnboardingService;
import com.uniservice.recruitment.service.RecruitmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/recruitment")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('RECRUITMENT_MANAGE') and @hrStepUp.verified(authentication)")
public class RecruitmentController {
    private final RecruitmentService service;
    private final OnboardingService onboarding;

    @GetMapping("/vacancies")
    public List<VacancyResponse> vacancies() { return service.listVacancies(); }

    @GetMapping("/vacancies/{id}")
    public VacancyResponse vacancy(@PathVariable Long id) { return service.getVacancy(id); }

    @PostMapping("/vacancies")
    public VacancyResponse create(@Valid @RequestBody VacancyRequest r, @AuthenticationPrincipal UserPrincipal p) {
        return service.createVacancy(r, p.getUser());
    }

    @PutMapping("/vacancies/{id}")
    public VacancyResponse update(@PathVariable Long id, @Valid @RequestBody VacancyRequest r,
                                  @AuthenticationPrincipal UserPrincipal p) {
        return service.updateVacancy(id, r, p.getUser());
    }

    @PostMapping("/vacancies/{id}/publish")
    public VacancyResponse publish(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.publish(id, p.getUser());
    }

    @PostMapping("/vacancies/{id}/close")
    public VacancyResponse close(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.close(id, p.getUser());
    }

    @GetMapping("/vacancies/{id}/applications")
    public List<ApplicationResponse> applications(@PathVariable Long id) { return service.listApplications(id); }

    @PostMapping("/applications/{id}/shortlist")
    public ApplicationResponse shortlist(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal p) {
        return service.shortlist(id, p.getUser());
    }

    @PostMapping("/applications/{id}/interview")
    public ApplicationResponse interview(@PathVariable Long id, @Valid @RequestBody InterviewRequest r,
                                         @AuthenticationPrincipal UserPrincipal p) {
        return service.scheduleInterview(id, r, p.getUser());
    }

    @PostMapping("/applications/{id}/feedback")
    public ApplicationResponse feedback(@PathVariable Long id, @Valid @RequestBody InterviewFeedbackRequest r,
                                        @AuthenticationPrincipal UserPrincipal p) {
        return service.recordInterviewFeedback(id, r, p.getUser());
    }

    @PostMapping("/applications/{id}/offer")
    public ApplicationResponse offer(@PathVariable Long id, @Valid @RequestBody OfferRequest r,
                                     @AuthenticationPrincipal UserPrincipal p) {
        return service.makeOffer(id, r, p.getUser());
    }

    @PostMapping("/applications/{id}/offer-response")
    public ApplicationResponse offerResponse(@PathVariable Long id, @RequestBody OfferResponseRequest r,
                                             @AuthenticationPrincipal UserPrincipal p) {
        return service.recordOfferResponse(id, r, p.getUser());
    }

    @PostMapping("/applications/{id}/reject")
    public ApplicationResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest r,
                                      @AuthenticationPrincipal UserPrincipal p) {
        return service.reject(id, r, p.getUser());
    }

    @PostMapping("/applications/{id}/hire")
    public HireResponse hire(@PathVariable Long id, @Valid @RequestBody HireRequest r,
                             @AuthenticationPrincipal UserPrincipal p) {
        return service.hire(id, r, p.getUser());
    }

    // ---- onboarding (HR) ----

    @GetMapping("/onboarding/open")
    public List<OnboardingTaskResponse> openTasks() { return onboarding.listOpen(); }

    @GetMapping("/onboarding/staff/{staffProfileId}")
    public List<OnboardingTaskResponse> staffTasks(@PathVariable Long staffProfileId) {
        return onboarding.listForStaff(staffProfileId);
    }

    @PostMapping("/onboarding/staff/{staffProfileId}")
    public OnboardingTaskResponse addTask(@PathVariable Long staffProfileId,
                                          @Valid @RequestBody OnboardingTaskRequest r,
                                          @AuthenticationPrincipal UserPrincipal p) {
        return onboarding.addTask(staffProfileId, r, p.getUser());
    }

    @PostMapping("/onboarding/tasks/{taskId}/complete")
    public OnboardingTaskResponse complete(@PathVariable Long taskId, @AuthenticationPrincipal UserPrincipal p) {
        return onboarding.complete(taskId, p.getUser());
    }

    @PostMapping("/onboarding/tasks/{taskId}/reopen")
    public OnboardingTaskResponse reopen(@PathVariable Long taskId, @AuthenticationPrincipal UserPrincipal p) {
        return onboarding.reopen(taskId, p.getUser());
    }
}
