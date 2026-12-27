package com.uniservice.visitors.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/** A visitor someone expects: one day, or a date range for repeat visits. Each arrival is a {@link VisitEntry}. */
@Entity
@Table(name = "visitor_visits")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Visit extends BaseEntity {
    @Column(name = "visit_code", nullable = false, unique = true, length = 10) private String visitCode;
    @Column(name = "visitor_name", nullable = false, length = 150) private String visitorName;
    @Column(name = "visitor_phone", length = 30) private String visitorPhone;
    @Column(length = 150) private String organisation;
    @Column(nullable = false, length = 300) private String purpose;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "host_user_id") private User host;
    @Column(name = "host_name", nullable = false, length = 150) private String hostName;
    @Column(nullable = false, length = 120) private String building;
    @Column(length = 120) private String office;
    @Column(name = "visit_date", nullable = false) private LocalDate visitDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(name = "expected_time") private LocalTime expectedTime;
    @Column(name = "vehicle_plate", length = 20) private String vehiclePlate;
    @Column(name = "walk_in", nullable = false) private boolean walkIn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private VisitStatus status = VisitStatus.SCHEDULED;
    @Column(name = "registered_by", nullable = false, length = 150) private String registeredBy;
    @Column(name = "host_decided_at") private Instant hostDecidedAt;

    public boolean covers(LocalDate day) { return !day.isBefore(visitDate) && !day.isAfter(endDate); }
}
