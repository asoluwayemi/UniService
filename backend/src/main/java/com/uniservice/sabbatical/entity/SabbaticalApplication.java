package com.uniservice.sabbatical.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A sabbatical or study fellowship: the application, its three approval steps, the bond, the reports and the return. */
@Entity
@Table(name = "sabbatical_applications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SabbaticalApplication extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private SabbaticalKind kind;
    @Column(name = "host_institution", nullable = false, length = 200) private String hostInstitution;
    @Column(nullable = false, length = 100) private String country;
    /** The degree programme, for a study fellowship. */
    @Column(length = 200) private String programme;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(nullable = false) private int months;
    @Column(name = "work_plan", nullable = false, length = 4000) private String workPlan;
    @Column(nullable = false, length = 500) private String funding;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supporting_document_id") private StoredDocument supportingDocument;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private SabbaticalStatus status = SabbaticalStatus.PENDING_HEAD;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "head_approver_id") private User headApprover;
    @Column(name = "head_decided_by") private String headDecidedBy;
    @Column(name = "head_decided_at") private Instant headDecidedAt;
    @Column(name = "head_comment", length = 1000) private String headComment;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "dean_approver_id") private User deanApprover;
    @Column(name = "dean_decided_by") private String deanDecidedBy;
    @Column(name = "dean_decided_at") private Instant deanDecidedAt;
    @Column(name = "dean_comment", length = 1000) private String deanComment;

    @Column(name = "hr_decided_by") private String hrDecidedBy;
    @Column(name = "hr_decided_at") private Instant hrDecidedAt;
    @Column(name = "hr_comment", length = 1000) private String hrComment;

    @Column(name = "withdrawn_at") private Instant withdrawnAt;

    /** The STUDY leave recorded for the approved period. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "leave_request_id") private LeaveRequest leaveRequest;

    /** Months of service owed after return; set when a study fellowship is approved. */
    @Column(name = "bond_months") private Integer bondMonths;
    @Column(name = "bond_signed_on") private LocalDate bondSignedOn;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "bond_document_id") private StoredDocument bondDocument;
    @Column(name = "bond_recorded_by") private String bondRecordedBy;

    @Column(name = "resumption_date") private LocalDate resumptionDate;
    @Column(name = "resumption_recorded_by") private String resumptionRecordedBy;

    @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("periodNo ASC")
    @Builder.Default
    private List<SabbaticalProgressReport> reports = new ArrayList<>();

    public boolean isStudy() { return kind == SabbaticalKind.STUDY_FELLOWSHIP; }
    public boolean needsBond() { return isStudy() && bondMonths != null && bondMonths > 0; }
}
