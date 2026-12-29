package com.uniservice.recruitment.controller;

import com.uniservice.recruitment.dto.ApplyRequest;
import com.uniservice.recruitment.dto.PublicVacancyResponse;
import com.uniservice.recruitment.service.RecruitmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Public careers endpoints (no login). The new hire's onboarding checklist is in com.uniservice.onboarding. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CareersController {
    private final RecruitmentService recruitment;

    @GetMapping("/careers/vacancies")
    public List<PublicVacancyResponse> openVacancies() { return recruitment.listOpenVacancies(); }

    @PostMapping("/careers/vacancies/{id}/apply")
    public ResponseEntity<Void> apply(@PathVariable Long id, @Valid @RequestBody ApplyRequest request) {
        recruitment.applyForVacancy(id, request);
        return ResponseEntity.noContent().build();
    }
}
