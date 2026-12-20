package com.uniservice.tenure.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "tenure_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenureEvent extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 30)
    private TenureEventType eventType;

    @Column(name = "previous_date") private LocalDate previousDate;
    @Column(name = "new_date") private LocalDate newDate;
    @Column(length = 1000) private String comment;
    @Column(name = "recorded_by") private String recordedBy;
}
