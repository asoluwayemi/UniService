package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A sick note from the staff clinic. {@code reason} is confidential: HR only ever sees the dates. */
@Entity
@Table(name = "sick_notes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SickNote extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "number_of_days", nullable = false) private int numberOfDays;
    @Column(name = "issuing_doctor", nullable = false, length = 200) private String issuingDoctor;
    @Column(nullable = false, length = 1000) private String reason;
    @OneToOne(fetch = FetchType.LAZY) @JoinColumn(name = "leave_request_id") private LeaveRequest leaveRequest;
}
