package com.uniservice.committees.dto;

import com.uniservice.committees.entity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class CommitteeDtos {
    private CommitteeDtos() {}

    // ---- requests ----

    public record CommitteeRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull CommitteeType type,
            Long orgUnitId,
            @Size(max = 20000) String termsOfReference,
            Long secretaryId) {}

    public record MemberRequest(
            @NotNull Long staffId,
            @NotNull MemberRole role,
            @NotNull MembershipBasis basis,
            @NotNull LocalDate termStart,
            LocalDate termEnd) {}

    public record MeetingRequest(
            @NotBlank @Size(max = 200) String title,
            @NotNull LocalDateTime startsAt,
            @Size(max = 200) String venue,
            @Size(max = 50000) String agenda) {}

    public record MinutesRequest(@Size(max = 100000) String minutes) {}

    public record AttendanceEntry(@NotNull Long staffId, @NotNull AttendanceStatus status) {}

    public record AttendanceRequest(@NotNull List<@Valid AttendanceEntry> entries) {}

    public record ActionRequest(
            @NotBlank @Size(max = 1000) String description,
            @NotNull Long ownerId,
            LocalDate dueOn) {}

    // ---- views ----

    public record StaffOption(Long id, String staffName, String staffNumber, String unitName) {}

    public record UnitOption(Long id, String name) {}

    public record CommitteeSummary(Long id, String name, CommitteeType type, String unitName, String secretaryName,
                                   CommitteeStatus status, LocalDate dissolvedOn, int memberCount, int termsEndingSoon,
                                   LocalDateTime nextMeeting) {}

    public record MemberView(Long id, Long staffId, String staffName, String staffNumber, MemberRole role,
                             MembershipBasis basis, LocalDate termStart, LocalDate termEnd, LocalDate endedOn,
                             boolean current, boolean endingSoon) {}

    public record AttendanceView(Long staffId, String staffName, AttendanceStatus status) {}

    public record ActionView(Long id, Long meetingId, Long committeeId, String committeeName, String meetingTitle,
                             LocalDateTime meetingDate, String description, Long ownerId, String ownerName,
                             LocalDate dueOn, ActionItemStatus status, Instant completedAt, String completedBy,
                             boolean overdue) {}

    /** A meeting in full, minutes included: only ever built for members and committee managers. */
    public record MeetingView(Long id, Long committeeId, String committeeName, String title, LocalDateTime startsAt,
                              String venue, String agenda, String minutes, String minutesFileName,
                              MeetingStatus status, List<AttendanceView> attendance, List<ActionView> actions) {}

    public record CommitteeDetail(Long id, String name, CommitteeType type, Long orgUnitId, String unitName,
                                  String termsOfReference, Long secretaryId, String secretaryName,
                                  CommitteeStatus status, LocalDate dissolvedOn, boolean canManageMeetings,
                                  boolean canManageMembers, List<MemberView> members, List<MeetingView> meetings) {}

    public record TermEnding(Long memberId, Long committeeId, String committeeName, String staffName, MemberRole role,
                             LocalDate termEnd, long daysLeft) {}

    public record MyMembership(Long committeeId, String committeeName, CommitteeType type, MemberRole role,
                               MembershipBasis basis, LocalDate termStart, LocalDate termEnd, boolean secretary) {}

    public record MeetingBrief(Long id, Long committeeId, String committeeName, String title, LocalDateTime startsAt,
                               String venue, MeetingStatus status, boolean hasMinutes) {}

    public record MyCommittees(List<MyMembership> memberships, List<MeetingBrief> upcoming, List<MeetingBrief> recent,
                               List<ActionView> actions) {}
}
