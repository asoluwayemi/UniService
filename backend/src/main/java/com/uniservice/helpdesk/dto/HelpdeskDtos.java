package com.uniservice.helpdesk.dto;

import com.uniservice.helpdesk.entity.HelpdeskCategory;
import com.uniservice.helpdesk.entity.TicketPriority;
import com.uniservice.helpdesk.entity.TicketStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class HelpdeskDtos {
    private HelpdeskDtos() {}

    public record TicketInput(@NotNull HelpdeskCategory category,
                              @NotBlank @Size(max = 200) String subject,
                              @NotBlank @Size(max = 4000) String message) {}

    public record AssignInput(Long assigneeId) {}

    public record PriorityInput(@NotNull TicketPriority priority) {}

    public record ResolveInput(@NotBlank @Size(max = 4000) String message) {}

    public record ReopenInput(@NotBlank @Size(max = 4000) String reason) {}

    public record TargetInput(@NotNull HelpdeskCategory category, @Min(1) @Max(60) int firstReplyDays,
                              @Min(1) @Max(120) int resolutionDays) {}

    public record TargetsInput(@NotEmpty List<@Valid TargetInput> targets) {}

    public record FileInfo(String fileName, long sizeBytes) {}

    public record MessageView(Long id, String authorName, boolean fromHr, boolean internal, String body,
                              FileInfo attachment, Instant createdAt) {}

    /** One ticket in a list. {@code overdue} is set when a service target has been missed. */
    public record TicketSummary(Long id, String reference, Long staffProfileId, String staffName, String staffNumber,
                                String unitName, HelpdeskCategory category, String subject, TicketStatus status,
                                TicketPriority priority, Long assigneeId, String assigneeName, Instant createdAt,
                                Instant updatedAt, LocalDate firstReplyDue, LocalDate resolutionDue,
                                Instant firstRepliedAt, Instant resolvedAt, Instant closedAt, boolean autoClosed,
                                LocalDate reopenUntil, boolean firstReplyOverdue, boolean resolutionOverdue,
                                boolean overdue) {}

    public record TicketDetail(TicketSummary ticket, List<MessageView> messages, boolean canReopen) {}

    public record Officer(Long id, String name) {}

    public record ServiceTarget(HelpdeskCategory category, int firstReplyDays, int resolutionDays) {}

    public record MonthCount(String month, HelpdeskCategory category, long count) {}

    public record CategoryStats(HelpdeskCategory category, long tickets, Double averageFirstReplyHours,
                                Double averageResolutionHours, Integer firstReplyTargetMetPercent) {}

    public record Report(LocalDate from, LocalDate to, long tickets, Double averageFirstReplyHours,
                         Double averageResolutionHours, List<MonthCount> byMonth, List<CategoryStats> byCategory) {}
}
