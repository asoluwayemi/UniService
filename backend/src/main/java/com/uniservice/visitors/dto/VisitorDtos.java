package com.uniservice.visitors.dto;

import com.uniservice.visitors.entity.IdType;
import com.uniservice.visitors.entity.VisitStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class VisitorDtos {
    private VisitorDtos() {}

    /** A staff member registering a visitor they expect. They are the host. */
    public record VisitRequest(
            @NotBlank @Size(max = 150) String visitorName,
            @Size(max = 30) String visitorPhone,
            @Size(max = 150) String organisation,
            @NotBlank @Size(max = 300) String purpose,
            @NotBlank @Size(max = 120) String building,
            @Size(max = 120) String office,
            @NotNull LocalDate visitDate,
            LocalDate endDate,
            LocalTime expectedTime,
            @Size(max = 20) String vehiclePlate) {}

    /** The desk recording someone who arrived unannounced; the chosen host must confirm. */
    public record WalkInRequest(
            @NotBlank @Size(max = 150) String visitorName,
            @Size(max = 30) String visitorPhone,
            @Size(max = 150) String organisation,
            @NotBlank @Size(max = 300) String purpose,
            @NotNull Long hostUserId,
            @NotBlank @Size(max = 120) String building,
            @Size(max = 120) String office,
            @Size(max = 20) String vehiclePlate) {}

    public record CheckInRequest(
            @NotNull IdType idType,
            @Size(max = 30) String badgeNumber,
            boolean overrideDenied,
            @Size(max = 300) String overrideReason) {}

    public record SearchRequest(@NotBlank @Size(max = 100) String query) {}

    public record DeniedRequest(@NotBlank @Size(max = 150) String fullName, @Size(max = 30) String phone,
                                @NotBlank @Size(max = 300) String reason) {}

    public record EntryResponse(Long id, Instant checkedInAt, Instant checkedOutAt, IdType idType, String badgeNumber,
                                boolean hasPhoto, String checkedInBy, String checkedOutBy, String deniedOverrideReason,
                                boolean overstay) {}

    public record DeniedMatch(Long id, String fullName, String reason) {}

    public record VisitResponse(Long id, String visitCode, String visitorName, String visitorPhone, String organisation,
                                String purpose, Long hostUserId, String hostName, String building, String office,
                                LocalDate visitDate, LocalDate endDate, LocalTime expectedTime, String vehiclePlate,
                                boolean walkIn, VisitStatus status, String registeredBy, Instant createdAt,
                                String stage, List<EntryResponse> entries, List<DeniedMatch> deniedMatches) {}

    public record OnSiteResponse(VisitResponse visit, EntryResponse entry) {}

    public record HostOption(Long userId, String name, String unitName, String designation) {}

    public record DayCount(LocalDate day, long visits) {}

    public record BuildingCount(String building, long visits) {}

    public record Report(LocalDate from, LocalDate to, long totalEntries, long overstays, List<DayCount> byDay,
                         List<BuildingCount> byBuilding, List<OnSiteResponse> entries) {}

    public record DeniedResponse(Long id, String fullName, String phone, String reason, boolean active, String addedBy,
                                 Instant createdAt, String removedBy, Instant removedAt) {}

    public record DeskSettings(String closingTime, int retentionMonths) {}
}
