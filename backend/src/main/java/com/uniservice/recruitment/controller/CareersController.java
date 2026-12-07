package com.uniservice.recruitment.controller;

import com.uniservice.recruitment.dto.ApplyRequest;
import com.uniservice.recruitment.dto.OnboardingTaskResponse;
import com.uniservice.recruitment.dto.PublicVacancyResponse;
import com.uniservice.recruitment.service.OnboardingService;
import com.uniservice.recruitment.service.RecruitmentService;
import com.uniservice.auth.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Public careers endpoints (no login) plus the signed-in staff member's own onboarding checklist. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CareersController {
    private final RecruitmentService recruitment;
    private final OnboardingService onboarding;

    @GetMapping("/careers/vacancies")
    public List<PublicVacancyResponse> openVacancies() { return recruitment.listOpenVacancies(); }

    @PostMapping("/careers/vacancies/{id}/apply")
    public ResponseEntity<Void> apply(@PathVariable Long id, @Valid @RequestBody ApplyRequest request) {
        recruitment.applyForVacancy(id, request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/onboarding/mine")
    public List<OnboardingTaskResponse> mine(@AuthenticationPrincipal UserPrincipal p) {
        return onboarding.listMine(p.getUser());
    }
}
