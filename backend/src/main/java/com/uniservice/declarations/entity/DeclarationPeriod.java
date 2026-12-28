package com.uniservice.declarations.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** A declaration round, e.g. "2026 annual declaration". No categories means every serving staff member. */
@Entity
@Table(name = "declaration_periods")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DeclarationPeriod extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(columnDefinition = "TEXT") private String instructions;
    @Column(name = "audience_categories", length = 100) private String audienceCategories;
    @Column(name = "opens_on", nullable = false) private LocalDate opensOn;
    @Column(nullable = false) private LocalDate deadline;
    /** Gifts worth more than this must be declared. */
    @Column(name = "gift_threshold", precision = 14, scale = 2) private BigDecimal giftThreshold;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private PeriodStatus status = PeriodStatus.DRAFT;
    @Column(name = "opened_at") private Instant openedAt;
    @Column(name = "opened_by") private String openedBy;
    @Column(name = "open_notice_sent_at") private Instant openNoticeSentAt;
    /** The smallest "days before the deadline" reminder already sent, so each reminder goes out once. */
    @Column(name = "last_reminder_days") private Integer lastReminderDays;
    @Column(name = "closed_at") private Instant closedAt;
    @Column(name = "closed_by") private String closedBy;

    /** Open and its start date has come; staff can declare (late, once the deadline has passed). */
    public boolean isLiveOn(LocalDate day) {
        return status == PeriodStatus.OPEN && !opensOn.isAfter(day);
    }

    public boolean isPastDeadlineOn(LocalDate day) {
        return deadline.isBefore(day);
    }

    public Set<StaffCategory> categories() {
        if (audienceCategories == null || audienceCategories.isBlank()) return Set.of();
        Set<StaffCategory> out = EnumSet.noneOf(StaffCategory.class);
        Arrays.stream(audienceCategories.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(StaffCategory::valueOf).forEach(out::add);
        return out;
    }

    public void setCategories(Collection<StaffCategory> categories) {
        audienceCategories = categories == null || categories.isEmpty() || categories.containsAll(EnumSet.allOf(StaffCategory.class))
                ? null : categories.stream().distinct().sorted().map(Enum::name).reduce((a, b) -> a + "," + b).orElse(null);
    }
}
