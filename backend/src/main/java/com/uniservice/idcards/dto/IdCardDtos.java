package com.uniservice.idcards.dto;

import com.uniservice.idcards.entity.IdCardRequestReason;
import com.uniservice.idcards.entity.IdCardRequestStatus;
import com.uniservice.idcards.entity.IdCardStatus;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class IdCardDtos {
    private IdCardDtos() {}

    /** {@code displayStatus} adds EXPIRED to the stored status for an active card past its date. */
    public record CardResponse(Long id, String cardNumber, String verificationCode, Long staffProfileId, String staffName,
                               String staffNumber, String designation, String unitName, StaffCategory category,
                               LocalDate issuedOn, LocalDate expiresOn, IdCardStatus status, String displayStatus,
                               String issuedBy, Instant endedAt, String endReason) {}

    public record RequestResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                  IdCardRequestReason reason, String note, boolean hasPhoto, IdCardRequestStatus status,
                                  String decisionComment, Instant createdAt, Instant decidedAt, Long issuedCardId) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String designation, String unitName,
                              boolean hasPhoto, String activeCardNumber, LocalDate suggestedExpiry) {}

    /** Issue a card; with {@code requestId}, the request's photo (if any) becomes the staff photo first. */
    public record IssueRequest(@NotNull Long staffProfileId, Long requestId, @NotNull LocalDate expiresOn) {}

    public record EndRequest(@NotNull IdCardStatus status, @NotBlank @Size(max = 500) String reason) {}

    public record DeclineRequest(@NotBlank @Size(max = 500) String reason) {}

    public record MyCards(List<CardResponse> cards, List<RequestResponse> requests, boolean hasPhoto) {}

    /** What the public card check shows; staff details only when the card exists. */
    public record Verification(String status, boolean valid, String cardNumber, String staffName, String staffNumber,
                               String designation, String unitName, LocalDate expiresOn, String institution,
                               boolean hasPhoto) {}
}
