package com.uniservice.surveys.dto;

import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.surveys.entity.QuestionType;
import com.uniservice.surveys.entity.SurveyKind;
import com.uniservice.surveys.entity.SurveyStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SurveyDtos {
    private SurveyDtos() {}

    // ---- HR: writing a survey ----

    public record QuestionRequest(
            @NotNull QuestionType type,
            @NotBlank @Size(max = 500) String prompt,
            boolean required,
            List<String> options) {}

    /** Saves a draft, or publishes it straight away when {@code publish} is true. */
    public record SurveyRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull SurveyKind kind,
            StaffCategory audienceCategory,
            List<Long> unitIds,
            boolean anonymous,
            @NotNull LocalDate opensOn,
            @NotNull LocalDate closesOn,
            @NotEmpty @Size(max = 50) List<@Valid QuestionRequest> questions,
            boolean publish) {}

    public record UnitOption(Long id, String name, String type) {}

    public record QuestionView(Long id, QuestionType type, String prompt, boolean required, List<String> options) {}

    public record ManagedSurvey(Long id, String title, String description, SurveyKind kind,
                                StaffCategory audienceCategory, List<UnitOption> units, String audienceLabel,
                                boolean anonymous, LocalDate opensOn, LocalDate closesOn, SurveyStatus status,
                                boolean open, boolean ended, Instant createdAt, Instant publishedAt, String publishedBy,
                                Instant closedAt, String closedBy, List<QuestionView> questions, long responseCount) {}

    // ---- HR: results ----

    public record OptionResult(String label, long count, double percent) {}

    /**
     * Results for one question. {@code hidden} is set on an anonymous survey while fewer than the minimum number of
     * people have answered the question; then no counts or text are given.
     */
    public record QuestionResult(Long questionId, QuestionType type, String prompt, boolean required, long answered,
                                 boolean hidden, List<OptionResult> options, Double average, List<String> texts) {}

    public record PersonRow(String staffName, String staffNumber, String unitName) {}

    /** {@code nonRespondents} is null for an anonymous survey, since it would also show who did answer. */
    public record Results(Long surveyId, String title, SurveyKind kind, boolean anonymous, SurveyStatus status,
                          LocalDate opensOn, LocalDate closesOn, int audienceSize, long responseCount,
                          double responseRate, int minimumForBreakdown, List<QuestionResult> questions,
                          List<PersonRow> nonRespondents) {}

    // ---- staff ----

    public record MySurvey(Long id, String title, String description, SurveyKind kind, boolean anonymous,
                           LocalDate opensOn, LocalDate closesOn, int questionCount, boolean responded,
                           Instant respondedAt) {}

    public record SurveyForm(Long id, String title, String description, SurveyKind kind, boolean anonymous,
                             LocalDate closesOn, List<QuestionView> questions) {}

    /** {@code choices} for choice and yes/no questions (yes is 0, no is 1), {@code rating} 1-5, or {@code text}. */
    public record AnswerRequest(@NotNull Long questionId, List<Integer> choices, Integer rating,
                                @Size(max = 4000) String text) {}

    public record ResponseRequest(@NotNull List<@Valid AnswerRequest> answers) {}
}
