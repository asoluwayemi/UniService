package com.uniservice.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record HireRequest(
        @NotBlank @Size(max = 30) String staffNumber,
        @NotNull LocalDate dateOfHire,
        @Size(max = 150) String designation) {
}
