package com.uniservice.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OfferRequest(@NotBlank @Size(max = 2000) String offerDetails) {
}
