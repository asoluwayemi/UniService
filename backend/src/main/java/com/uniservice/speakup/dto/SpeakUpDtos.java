package com.uniservice.speakup.dto;

import com.uniservice.speakup.entity.CaseKind;
import com.uniservice.speakup.entity.SpeakUpCategory;
import com.uniservice.speakup.entity.SpeakUpStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * Two views of a case. {@link ReporterView} is what the reporter sees: no internal notes, no handler name.
 * {@link HandlerView} is for the assigned handler only.
 */
public final class SpeakUpDtos {
    private SpeakUpDtos() {}

    // ---- requests ----

    /** {@code namedUserIds}: colleagues the report is about (they can never handle it). */
    public record SubmitRequest(@NotNull CaseKind kind, boolean anonymous, @NotNull SpeakUpCategory category,
                                @NotBlank @Size(max = 200) String subject, @NotBlank @Size(max = 8000) String description,
                                @Size(max = 1000) String otherPeople, @Size(max = 20) List<Long> namedUserIds) {}

    public record AccessRequest(@NotBlank @Size(max = 20) String reference, @NotBlank @Size(max = 40) String accessCode) {}

    public record AnonymousMessageRequest(@NotBlank @Size(max = 20) String reference, @NotBlank @Size(max = 40) String accessCode,
                                          @NotBlank @Size(max = 4000) String body) {}

    public record MessageRequest(@NotBlank @Size(max = 4000) String body) {}

    public record NoteRequest(@NotBlank @Size(max = 4000) String body) {}

    public record AssignRequest(@NotNull Long handlerUserId) {}

    /** {@code outcome} is required when closing (RESOLVED or DISMISSED). */
    public record StatusRequest(@NotNull SpeakUpStatus status, @Size(max = 4000) String outcome) {}

    // ---- responses ----

    /** Shown once, right after an anonymous report is filed. The code cannot be recovered later. */
    public record AnonymousReceipt(String reference, String accessCode) {}

    public record MessageView(Long id, boolean fromReporter, String author, String body, Instant sentAt) {}

    public record NoteView(Long id, String author, String body, Instant writtenAt) {}

    public record PersonView(Long userId, String name) {}

    public record ReporterView(Long id, String reference, CaseKind kind, boolean anonymous, SpeakUpCategory category,
                               String subject, String description, SpeakUpStatus status, boolean handlerAssigned,
                               String outcome, Instant submittedAt, Instant closedAt, List<MessageView> messages) {}

    /** A row in the handler's lists. Unassigned rows carry no subject: the content is for the assigned handler only. */
    public record CaseSummary(Long id, String reference, CaseKind kind, boolean anonymous, SpeakUpCategory category,
                              String subject, SpeakUpStatus status, boolean awaitingHandler, Instant submittedAt) {}

    public record HandlerQueue(List<CaseSummary> mine, List<CaseSummary> unassigned) {}

    public record HandlerView(Long id, String reference, CaseKind kind, boolean anonymous, String reporterName,
                              SpeakUpCategory category, String subject, String description, String otherPeople,
                              List<PersonView> namedPeople, SpeakUpStatus status, String handlerName, Instant assignedAt,
                              boolean awaitingHandler, String outcome, Instant submittedAt, Instant closedAt,
                              List<MessageView> messages, List<NoteView> notes) {}
}
