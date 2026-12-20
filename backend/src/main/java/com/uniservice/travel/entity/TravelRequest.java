package com.uniservice.travel.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A request to travel on duty, its two approval steps and, after the trip, the traveller's report. */
@Entity
@Table(name = "travel_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TravelRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private TravelPurpose purpose;
    @Column(name = "purpose_details", nullable = false, length = 1000) private String purposeDetails;
    @Column(nullable = false, length = 200) private String destination;
    @Column(nullable = false) private boolean international;
    @Column(name = "departure_date", nullable = false) private LocalDate departureDate;
    @Column(name = "return_date", nullable = false) private LocalDate returnDate;
    @Enumerated(EnumType.STRING) @Column(name = "transport_mode", nullable = false, length = 20) private TransportMode transportMode;
    @Column(name = "funding_source", nullable = false, length = 200) private String fundingSource;
    @Column(name = "estimated_cost", nullable = false, precision = 14, scale = 2) private BigDecimal estimatedCost;

    @ElementCollection
    @CollectionTable(name = "travel_cost_lines", joinColumns = @JoinColumn(name = "travel_request_id"))
    @OrderColumn(name = "line_no")
    @Builder.Default
    private List<TravelCostLine> costLines = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supporting_document_id") private StoredDocument supportingDocument;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private TravelStatus status = TravelStatus.PENDING_HEAD;

    /** The head of unit asked to approve, fixed when the request is sent. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "head_approver_id") private User headApprover;
    @Column(name = "head_decided_by") private String headDecidedBy;
    @Column(name = "head_decided_at") private Instant headDecidedAt;
    @Column(name = "head_amount", precision = 14, scale = 2) private BigDecimal headAmount;
    @Column(name = "head_comment", length = 1000) private String headComment;

    @Column(name = "final_decided_by") private String finalDecidedBy;
    @Column(name = "final_decided_at") private Instant finalDecidedAt;
    @Column(name = "approved_amount", precision = 14, scale = 2) private BigDecimal approvedAmount;
    @Column(name = "final_comment", length = 1000) private String finalComment;

    @Column(name = "withdrawn_at") private Instant withdrawnAt;

    @Column(name = "report_summary", length = 4000) private String reportSummary;
    @Column(name = "report_actual_cost", precision = 14, scale = 2) private BigDecimal reportActualCost;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "report_document_id") private StoredDocument reportDocument;
    @Column(name = "report_submitted_at") private Instant reportSubmittedAt;

    public boolean hasReport() { return reportSubmittedAt != null; }
}
