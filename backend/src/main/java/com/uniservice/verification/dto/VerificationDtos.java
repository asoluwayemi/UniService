package com.uniservice.verification.dto;

import com.uniservice.documents.entity.DocumentType;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.verification.entity.ExerciseStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class VerificationDtos {
    private VerificationDtos() {}

    /** NOT_STARTED is never stored: it is a staff member in the audience with no submission. */
    public enum RowStatus { NOT_STARTED, SUBMITTED, QUERIED, ACCEPTED }

    public record UnitOption(Long id, String name, String code, String type) {}

    // ---- staff ----

    public record MyExercise(Long id, String title, String instructions, LocalDate opensOn, LocalDate closesOn,
                             boolean pastClose, RowStatus status, Instant submittedAt, String queryNote,
                             Instant acceptedAt, boolean salaryHeld) {}

    public record DetailField(String key, String label, String value) {}

    /** One group of details that is corrected together, as one profile change request. */
    public record DetailGroup(ChangeType changeType, String label, List<DetailField> fields, String display,
                              boolean changePending) {}

    public record DocumentCheck(DocumentType type, String label, boolean onFile, List<String> titles) {}

    public record VerificationForm(Long exerciseId, String title, String instructions, LocalDate closesOn,
                                   boolean pastClose, RowStatus status, String queryNote,
                                   List<DetailGroup> details, List<DocumentCheck> documents, List<UnitOption> units) {}

    /**
     * {@code corrections} holds only the groups the staff member says are wrong, each with the correct values; every
     * group left out is confirmed as it stands.
     */
    public record SubmitRequest(Map<ChangeType, Map<String, String>> corrections,
                                boolean documentsConfirmed,
                                @Size(max = 1000) String note) {}

    // ---- HR ----

    public record ExerciseRequest(@NotBlank @Size(max = 200) String title,
                                  @Size(max = 4000) String instructions,
                                  StaffCategory audienceCategory,
                                  List<Long> unitIds,
                                  @NotNull LocalDate opensOn,
                                  @NotNull LocalDate closesOn,
                                  List<DocumentType> requiredDocuments,
                                  boolean open) {}

    public record Counts(long audience, long verified, long awaitingReview, long queried, long notYet) {}

    public record ManagedExercise(Long id, String title, String instructions, StaffCategory audienceCategory,
                                  List<UnitOption> units, String audienceLabel, LocalDate opensOn, LocalDate closesOn,
                                  List<DocumentType> requiredDocuments, ExerciseStatus status, boolean live,
                                  boolean pastClose, Instant openedAt, String openedBy, Instant closedAt, String closedBy,
                                  Counts counts) {}

    public record UnitProgress(Long unitId, String unitName, Counts counts) {}

    public record SubmissionRow(Long staffProfileId, String staffName, String staffNumber, String unitName,
                                RowStatus status, Long submissionId, Instant submittedAt, List<String> corrections,
                                List<Long> changeRequestIds, List<DocumentType> missingDocuments, String staffNote,
                                String queryNote, Instant acceptedAt, String acceptedBy, boolean salaryHeld) {}

    public record Progress(ManagedExercise exercise, List<UnitProgress> units, List<SubmissionRow> rows) {}

    public record QueryRequest(@NotBlank @Size(max = 1000) String note) {}

    public record AcceptRequest(@Size(max = 1000) String comment) {}

    public record HoldRequest(@NotEmpty List<Long> staffProfileIds, @Size(max = 300) String note) {}

    public record LiftRequest(@NotBlank @Size(max = 500) String note) {}

    public record HoldResult(int held, int alreadyHeld) {}

    public record ActiveHold(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                             Long exerciseId, String exerciseTitle, String reason, Instant placedAt, String placedBy) {}
}
