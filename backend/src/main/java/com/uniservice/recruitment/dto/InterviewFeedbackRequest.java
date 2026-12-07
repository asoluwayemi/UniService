package com.uniservice.recruitment.dto;

import jakarta.validation.constraints.*;

public record InterviewFeedbackRequest(@Min(1) @Max(5) int rating, @Size(max = 2000) String notes) {
}
