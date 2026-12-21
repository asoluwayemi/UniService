package com.uniservice.committees.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "committee_attendance")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CommitteeAttendance extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "meeting_id") private CommitteeMeeting meeting;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private AttendanceStatus status;
}
