package com.uniservice.medical.dto;

import com.uniservice.medical.entity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Medical records as other people see them. Confidential fields ({@code clinicalNotes}, a sick note's {@code reason}
 * and {@code issuingDoctor}) are filled only for medical staff and for the record's owner; for HR they are always null.
 */
public final class MedicalDtos {
    private MedicalDtos() {}

    public record FitnessCheckResponse(Long id, Long staffProfileId, FitnessCheckType checkType, LocalDate checkDate,
                                       String examiner, FitnessOutcome outcome, String restrictions, LocalDate reviewDate,
                                       LocalDate nextDueDate, boolean current, String clinicalNotes) {}

    /** {@code label} is always "Sick leave": the only description HR ever gets. */
    public record SickNoteResponse(Long id, Long staffProfileId, LocalDate startDate, LocalDate endDate, int numberOfDays,
                                   String label, boolean recordedAsLeave, String issuingDoctor, String reason) {}

    public record DependantResponse(Long id, String fullName, DependantRelationship relationship, LocalDate dateOfBirth,
                                    String cardNumber) {}

    public record EnrolmentResponse(Long id, InsuranceScheme scheme, String hmoName, String membershipNumber, String plan,
                                    LocalDate startDate, LocalDate endDate, List<DependantResponse> dependants,
                                    Long healthSchemeId, String healthSchemeName, String providerName) {}

    public record DependantChangeResponse(Long id, Long staffProfileId, String staffName, String staffNumber,
                                          DependantChangeType changeType, Long dependantId, String fullName,
                                          DependantRelationship relationship, LocalDate dateOfBirth,
                                          DependantChangeStatus status, String decisionComment, Instant createdAt,
                                          Instant decidedAt) {}

    /** One person's medical file. {@code clinicalAccess} tells the page whether notes and reasons were included. */
    public record MedicalFile(Long staffProfileId, String staffName, String staffNumber, String unitName,
                              boolean clinicalAccess, List<FitnessCheckResponse> fitnessChecks,
                              List<SickNoteResponse> sickNotes, EnrolmentResponse insurance,
                              List<DependantChangeResponse> dependantRequests) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String unitName) {}

    public record DueCheck(Long fitnessCheckId, Long staffProfileId, String staffName, String staffNumber,
                           FitnessCheckType lastCheckType, FitnessOutcome lastOutcome, LocalDate nextDueDate, boolean overdue) {}

    public record RecordFitnessCheck(@NotNull Long staffProfileId, @NotNull FitnessCheckType checkType,
                                     @NotNull LocalDate checkDate, @NotBlank @Size(max = 200) String examiner,
                                     @NotNull FitnessOutcome outcome, @Size(max = 1000) String restrictions,
                                     LocalDate reviewDate, LocalDate nextDueDate, @Size(max = 4000) String clinicalNotes) {}

    public record RecordSickNote(@NotNull Long staffProfileId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                                 @NotBlank @Size(max = 200) String issuingDoctor, @NotBlank @Size(max = 1000) String reason,
                                 boolean recordAsLeave) {}

    public record DependantInput(@NotBlank @Size(max = 200) String fullName, @NotNull DependantRelationship relationship,
                                 LocalDate dateOfBirth) {}

    public record SaveEnrolment(@NotNull InsuranceScheme scheme, @Size(max = 200) String hmoName,
                                @NotBlank @Size(max = 100) String membershipNumber, @Size(max = 100) String plan,
                                @NotNull LocalDate startDate, LocalDate endDate,
                                @Valid @Size(max = 20) List<DependantInput> dependants) {}

    public record DecisionRequest(@Size(max = 500) String comment) {}
}
