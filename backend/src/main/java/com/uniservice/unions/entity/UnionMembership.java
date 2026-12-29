package com.uniservice.unions.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * A staff member's membership of a union. Dues are deducted for every payroll month in which the staff member is a
 * member on the last day of the month: the month they join counts, and the month they leave counts only if the exit
 * date is the last day of that month.
 */
@Entity
@Table(name = "union_memberships")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class UnionMembership extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "union_id") private StaffUnion union;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "join_date", nullable = false) private LocalDate joinDate;
    /** Last day of membership; null while still a member. */
    @Column(name = "exit_date") private LocalDate exitDate;
    @Column(name = "exit_reason", length = 255) private String exitReason;
    @Column(length = 255) private String note;

    public boolean isCurrent() {
        return exitDate == null;
    }

    /** Whether dues are owed for this payroll month: a member on its last day. */
    public boolean duesOwedFor(YearMonth period) {
        LocalDate end = period.atEndOfMonth();
        return !joinDate.isAfter(end) && (exitDate == null || !exitDate.isBefore(end));
    }
}
