package com.uniservice.recruitment.dto;

import com.uniservice.recruitment.entity.ApplicationStatus;

import java.time.Instant;

public record ApplicationResponse(
        Long id, Long vacancyId, String vacancyTitle,
        String firstName, String lastName, String email, String phone,
        String coverLetter, String cvUrl, ApplicationStatus status,
        Instant appliedAt, Instant interviewAt, String interviewNotes, Integer rating,
        String offerDetails, Instant offeredAt, String rejectionReason, Long staffProfileId) {
}
