package com.uniservice.letters.dto;

import com.uniservice.letters.entity.LetterRequestStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class LetterDtos {
    private LetterDtos() {}

    public record TemplateResponse(Long id, String code, String name, String heading, String addressee, String body,
                                   String closing, boolean selfService, boolean active) {}

    public record TemplateRequest(
            @NotBlank @Size(max = 40) @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "Use letters, digits and underscores") String code,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 200) String heading,
            @Size(max = 500) String addressee,
            @NotBlank @Size(max = 20000) String body,
            @NotBlank @Size(max = 60) String closing,
            boolean selfService,
            boolean active) {}

    /** A placeholder that can go in a template, and what it means. */
    public record Placeholder(String key, String description) {}

    public record PreviewRequest(@NotNull Long staffProfileId, Long templateId, Long requestId,
                                 @Size(max = 500) String addressee, @Size(max = 500) String purpose) {}

    /** The letter filled in from the staff record. {@code missing} lists placeholders the record could not fill. */
    public record Preview(String heading, String addressee, String body, String closing, List<String> missing) {}

    public record IssueRequest(
            @NotNull Long staffProfileId,
            Long templateId,
            Long requestId,
            @NotBlank @Size(max = 200) String heading,
            @Size(max = 500) String addressee,
            @NotBlank @Size(max = 20000) String body,
            @NotBlank @Size(max = 60) String closing,
            @NotBlank @Size(max = 150) String signatoryName,
            @NotBlank @Size(max = 150) String signatoryTitle) {}

    public record LetterResponse(Long id, String referenceNo, String verificationCode, Long staffProfileId,
                                 String staffName, String staffNumber, String templateName, String heading,
                                 String addressee, String body, String closing, String signatoryName,
                                 String signatoryTitle, String issuedBy, Instant issuedAt, Instant revokedAt,
                                 String revokeReason) {}

    public record RevokeRequest(@NotBlank @Size(max = 500) String reason) {}

    public record StaffRequest(@NotNull Long templateId, @NotBlank @Size(max = 500) String purpose,
                               @Size(max = 500) String addressee) {}

    public record DeclineRequest(@NotBlank @Size(max = 500) String comment) {}

    public record RequestResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
                                  Long templateId, String templateName, String purpose, String addressee,
                                  LetterRequestStatus status, String decisionComment, Instant createdAt,
                                  Instant decidedAt, Long issuedLetterId) {}

    public record RequestableTemplate(Long id, String name, String heading) {}

    public record MyLetters(List<LetterResponse> letters, List<RequestResponse> requests,
                            List<RequestableTemplate> requestable) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String orgUnitName) {}

    /** What anyone holding a letter can check, without signing in. */
    public record Verification(boolean valid, String status, String referenceNo, String heading, String staffName,
                               Instant issuedAt, Instant revokedAt, String institution) {}
}
