package com.uniservice.committees.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import com.uniservice.storage.entity.StoredDocument;
import java.time.LocalDateTime;

@Entity
@Table(name = "committee_meetings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CommitteeMeeting extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "committee_id") private Committee committee;
    @Column(nullable = false, length = 200) private String title;
    @Column(name = "starts_at", nullable = false) private LocalDateTime startsAt;
    @Column(length = 200) private String venue;
    @Column(columnDefinition = "TEXT") private String agenda;
    @Column(columnDefinition = "TEXT") private String minutes;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "minutes_document_id") private StoredDocument minutesDocument;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private MeetingStatus status = MeetingStatus.SCHEDULED;
}
