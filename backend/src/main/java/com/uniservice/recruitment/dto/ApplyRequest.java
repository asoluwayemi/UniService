package com.uniservice.recruitment.dto;

import jakarta.validation.constraints.*;

public record ApplyRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 120) String email,
        @Size(max = 30) String phone,
        @Size(max = 4000) String coverLetter,
        @Size(max = 500) String cvUrl) {
}
