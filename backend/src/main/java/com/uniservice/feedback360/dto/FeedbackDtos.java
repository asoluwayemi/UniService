package com.uniservice.feedback360.dto;

import com.uniservice.feedback360.entity.ParticipantStatus;
import com.uniservice.feedback360.entity.RaterRelationship;
import com.uniservice.feedback360.entity.RoundStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public final class FeedbackDtos {
    private FeedbackDtos() {}

    // ---- input ----

    public record RoundInput(@NotBlank @Size(max = 200) String title,
                             @NotNull LocalDate opensOn,
                             @NotNull LocalDate closesOn,
                             @NotEmpty List<Long> staffProfileIds,
                             List<@NotBlank @Size(max = 300) String> questions) {}

    public record NomineeInput(@NotNull Long userId, @NotNull RaterRelationship relationship) {}

    public record NominationsInput(@NotNull List<@Valid NomineeInput> raters) {}

    public record ApprovalInput(boolean approve, @Size(max = 1000) String comment, List<@Valid NomineeInput> addRaters) {}

    public record AnswerInput(@NotNull Long questionId, @Min(1) @Max(5) int score, @Size(max = 2000) String comment) {}

    public record AnswersInput(@NotEmpty List<@Valid AnswerInput> answers) {}

    public record AttachInput(@NotNull Integer year) {}

    // ---- output ----

    public record QuestionResponse(Long id, String text) {}

    public record RoundResponse(Long id, String title, LocalDate opensOn, LocalDate closesOn, RoundStatus status,
                                List<QuestionResponse> questions, int participants) {}

    /** A rater on the list, as the subject and supervisor see it: no sign of whether they have answered. */
    public record NomineeResponse(Long userId, String name, RaterRelationship relationship, boolean addedBySupervisor) {}

    public record ParticipantResponse(Long id, Long roundId, String roundTitle, LocalDate opensOn, LocalDate closesOn,
                                      RoundStatus roundStatus, Long subjectProfileId, String subjectName, String supervisorName,
                                      ParticipantStatus status, String supervisorComment, List<NomineeResponse> raters,
                                      Long appraisalFormId, boolean viewerIsSubject, boolean viewerIsSupervisor) {}

    /** Someone the signed-in user has been asked to rate (or themself). */
    public record RatingRequest(Long raterId, Long participantId, String subjectName, RaterRelationship relationship,
                                boolean self, String roundTitle, LocalDate closesOn, List<QuestionResponse> questions) {}

    /**
     * One question's results. {@code average} and {@code comments} are only filled once enough raters have answered;
     * comments come in random order and never with a name.
     */
    public record QuestionResult(Long questionId, String text, Double average, Integer selfScore, String selfComment,
                                 List<String> comments) {}

    public record Report(Long participantId, String subjectName, String roundTitle, int invited, int answered,
                         int threshold, boolean shown, boolean selfAnswered, Double overallAverage, Double selfAverage,
                         List<QuestionResult> questions) {}

    /** For HR: who has answered, never what they said. */
    public record RaterStatus(String name, RaterRelationship relationship, boolean answered) {}

    public record ParticipantProgress(Long participantId, String subjectName, String supervisorName, ParticipantStatus status,
                                      int invited, int answered, boolean selfAnswered, List<RaterStatus> raters) {}

    public record RoundDetail(RoundResponse round, List<ParticipantProgress> participants) {}
}
