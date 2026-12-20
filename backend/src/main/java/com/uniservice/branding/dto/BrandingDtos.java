package com.uniservice.branding.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class BrandingDtos {
    private BrandingDtos() {}

    /** What every visitor, signed in or not, needs to draw the app in the university's colours. */
    public record Branding(
            String name,
            String shortName,
            String tagline,
            String primaryColor,
            String address,
            String contactEmail,
            String website,
            String logoUrl) {}

    public record BrandingRequest(
            @NotBlank @Size(min = 2, max = 150) String name,
            @NotBlank @Size(max = 30) String shortName,
            @Size(max = 200) String tagline,
            @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "must be a colour like #1d4ed8") String primaryColor,
            @Size(max = 300) String address,
            @Email @Size(max = 150) String contactEmail,
            @Size(max = 200) @Pattern(regexp = "^$|^https?://\\S+$", message = "must start with http:// or https://") String website) {}

    public record Logo(byte[] bytes, String contentType, long version) {}
}
