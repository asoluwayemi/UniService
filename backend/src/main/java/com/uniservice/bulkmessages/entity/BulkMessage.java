package com.uniservice.bulkmessages.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * An email and/or SMS from HR to many staff. Hand-picked staff, when any, are the whole audience; otherwise it goes
 * to every serving staff member matching all the filters set (category, units with their sub-units, grade range).
 */
@Entity
@Table(name = "bulk_messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BulkMessage extends BaseEntity {
    @Column(nullable = false, length = 200) private String subject;
    @Column(nullable = false, columnDefinition = "TEXT") private String body;
    @Column(name = "sms_text", length = 1000) private String smsText;
    @Column(name = "send_email", nullable = false) private boolean sendEmail;
    @Column(name = "send_sms", nullable = false) private boolean sendSms;
    @Enumerated(EnumType.STRING) @Column(name = "audience_category", length = 20) private StaffCategory audienceCategory;
    @Column(name = "grade_min") private Integer gradeMin;
    @Column(name = "grade_max") private Integer gradeMax;
    @Column(name = "audience_label", nullable = false, length = 500) private String audienceLabel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attachment_document_id")
    private StoredDocument attachment;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private BulkMessageStatus status;
    @Column(name = "scheduled_for") private Instant scheduledFor;
    @Column(name = "sms_provider", length = 30) private String smsProvider;
    @Column(name = "requested_by") private String requestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_user_id")
    private User requestedByUser;

    @Column(name = "started_at") private Instant startedAt;
    @Column(name = "finished_at") private Instant finishedAt;
    @Column(name = "cancelled_at") private Instant cancelledAt;
    @Column(name = "cancelled_by") private String cancelledBy;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "bulk_message_units",
            joinColumns = @JoinColumn(name = "message_id"),
            inverseJoinColumns = @JoinColumn(name = "org_unit_id"))
    @Builder.Default
    private Set<OrgUnit> units = new HashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "bulk_message_staff",
            joinColumns = @JoinColumn(name = "message_id"),
            inverseJoinColumns = @JoinColumn(name = "staff_profile_id"))
    @Builder.Default
    private Set<StaffProfile> chosenStaff = new HashSet<>();
}
