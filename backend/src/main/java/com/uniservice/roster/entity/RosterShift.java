package com.uniservice.roster.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One staff member on one shift on one day. {@code startsAt} and {@code endsAt} are copied from the shift type when the
 * shift is assigned (a night shift ends the next day), so clashes can be found with a plain time-window query.
 */
@Entity
@Table(name = "roster_shifts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class RosterShift extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "roster_id") private Roster roster;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "shift_type_id") private ShiftType shiftType;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "shift_date", nullable = false) private LocalDate shiftDate;
    @Column(name = "starts_at", nullable = false) private LocalDateTime startsAt;
    @Column(name = "ends_at", nullable = false) private LocalDateTime endsAt;
    @Column(length = 500) private String note;
}
