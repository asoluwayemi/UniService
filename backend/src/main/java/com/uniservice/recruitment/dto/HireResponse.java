package com.uniservice.recruitment.dto;

/** The temporary password is shown exactly once, to the HR officer who completed the hire. */
public record HireResponse(Long applicationId, Long staffProfileId, String username, String temporaryPassword) {
}
