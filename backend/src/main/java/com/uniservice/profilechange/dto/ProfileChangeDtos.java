package com.uniservice.profilechange.dto;

import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

public final class ProfileChangeDtos {
    private ProfileChangeDtos() {}

    public record CreateChangeRequest(@NotNull ChangeType changeType,
                                      @NotEmpty Map<String, String> values,
                                      @NotBlank @Size(max = 1000) String reason) {}

    public record ReviewRequest(@Size(max = 1000) String comment) {}

    /**
     * {@code currentValues} are the record's values now (shown to the reviewer while pending); {@code previousValues}
     * are what was replaced, kept once approved.
     */
    public record ChangeRequestResponse(Long id, Long staffProfileId, String staffName, String staffNumber,
                                        String requestedByUsername, ChangeType changeType, String changeLabel,
                                        Map<String, String> requestedValues, Map<String, String> currentValues,
                                        Map<String, String> previousValues, String reason, ChangeStatus status,
                                        String reviewedBy, Instant reviewedAt, String reviewComment, Instant createdAt) {}
}
