package com.uniservice.transport.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.travel.entity.TravelRequest;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDateTime;

/** A request for a university vehicle, its approvals, the vehicle and driver assigned and the driver's trip log. */
@Entity
@Table(name = "transport_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TransportRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    /** The approved duty-travel request this transport is for, if any. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "travel_request_id") private TravelRequest travelRequest;
    @Column(nullable = false, length = 500) private String purpose;
    @Column(nullable = false, length = 200) private String pickup;
    @Column(nullable = false, length = 200) private String destination;
    @Column(name = "depart_at", nullable = false) private LocalDateTime departAt;
    @Column(name = "return_at", nullable = false) private LocalDateTime returnAt;
    @Column(nullable = false) private int passengers;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private TransportStatus status = TransportStatus.PENDING_HEAD;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "head_approver_id") private User headApprover;
    @Column(name = "head_decided_by") private String headDecidedBy;
    @Column(name = "head_decided_at") private Instant headDecidedAt;
    @Column(name = "head_comment", length = 1000) private String headComment;

    @Column(name = "officer_decided_by") private String officerDecidedBy;
    @Column(name = "officer_decided_at") private Instant officerDecidedAt;
    @Column(name = "officer_comment", length = 1000) private String officerComment;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "vehicle_id") private Vehicle vehicle;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "driver_id") private Driver driver;

    @Column(name = "withdrawn_at") private Instant withdrawnAt;

    @Column(name = "odometer_out") private Integer odometerOut;
    @Column(name = "odometer_in") private Integer odometerIn;
    @Column(name = "actual_depart_at") private LocalDateTime actualDepartAt;
    @Column(name = "actual_return_at") private LocalDateTime actualReturnAt;
    @Column(name = "trip_notes", length = 1000) private String tripNotes;
    @Column(name = "logged_by") private String loggedBy;

    /** Kilometres driven, once both readings are in. */
    public Integer distanceKm() {
        return odometerOut == null || odometerIn == null ? null : odometerIn - odometerOut;
    }
}
