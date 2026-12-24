package com.uniservice.sabbatical.dto;

import com.uniservice.sabbatical.entity.SabbaticalKind;
import com.uniservice.sabbatical.entity.SabbaticalStatus;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SabbaticalDtos {
    private SabbaticalDtos() {}

    public record ApplicationInput(@NotNull SabbaticalKind kind,
                                   @NotBlank @Size(max = 200) String hostInstitution,
                                   @NotBlank @Size(max = 100) String country,
                                   @Size(max = 200) String programme,
                                   @NotNull LocalDate startDate,
                                   @NotNull LocalDate endDate,
                                   @NotBlank @Size(max = 4000) String workPlan,
                                   @NotBlank @Size(max = 500) String funding) {}

    public record Decision(boolean approve, @Size(max = 1000) String comment) {}

    public record ResumptionInput(@NotNull LocalDate resumptionDate) {}

    /** Whether the staff member may apply now, for each kind, with what is still missing. */
    public record Eligibility(boolean sabbaticalEligible, List<String> sabbaticalReasons, LocalDate sabbaticalEligibleFrom,
                              boolean studyEligible, List<String> studyReasons, int requiredYears, double yearsOfService,
                              LocalDate serviceCountedFrom, int maxSabbaticalMonths, int maxStudyMonths, int bondMultiplier) {}

    public record FileInfo(String fileName, long sizeBytes) {}

    public record ReportResponse(Long id, int periodNo, LocalDate dueDate, String summary, FileInfo document,
                                 FileInfo hostReport, Instant submittedAt) {}

    /** One report that should be filed: its number, when it is due and whether it is late. */
    public record ReportDue(int periodNo, LocalDate dueDate, boolean overdue) {}

    /** The return-of-service the bond asks for, counted from the resumption date. */
    public record ServiceBond(Long applicationId, int bondMonths, boolean signed, LocalDate signedOn, FileInfo document,
                              LocalDate resumptionDate, LocalDate servedUntil, int monthsServed, int monthsOwed,
                              boolean served, boolean leftOwing) {}

    public record ApplicationResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                      SabbaticalKind kind, String hostInstitution, String country, String programme,
                                      LocalDate startDate, LocalDate endDate, int months, String workPlan, String funding,
                                      FileInfo supportingDocument, SabbaticalStatus status,
                                      String headApproverName, String headDecidedBy, Instant headDecidedAt, String headComment,
                                      String deanApproverName, String deanDecidedBy, Instant deanDecidedAt, String deanComment,
                                      String hrDecidedBy, Instant hrDecidedAt, String hrComment,
                                      Instant createdAt, Instant withdrawnAt, Long leaveRequestId,
                                      List<ReportResponse> reports, List<ReportDue> reportsDue, boolean reportOverdue,
                                      ServiceBond bond, LocalDate resumptionDate, boolean awaitingResumption) {}

    public record Counts(int pendingHr, int awaitingBond, int overdueReports, int awaitingResumption, int owingService) {}

    public record ManageList(List<ApplicationResponse> applications, Counts counts) {}
}
