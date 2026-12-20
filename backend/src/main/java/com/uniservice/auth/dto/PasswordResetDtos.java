package com.uniservice.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class PasswordResetDtos {
    private PasswordResetDtos() {}

    /** Whether self-service reset can be offered: it needs notification email to be configured. */
    public record ResetAvailability(boolean available) {}

    public record ResetRequest(@NotBlank @Size(max = 255) String identifier) {}

    public record ResetConfirm(@NotBlank @Size(max = 200) String token,
                               @NotBlank @Size(min = 8, max = 128, message = "Use at least 8 characters") String newPassword) {}

    public record ResetMessage(String message) {}
}
