package com.uniservice.bulkmessages.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One person on one channel: what address was used and whether it went out. */
@Entity
@Table(name = "bulk_message_deliveries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BulkMessageDelivery extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false)
    private BulkMessage message;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staff;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) private DeliveryChannel channel;
    @Column(length = 255) private String address;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private DeliveryStatus status;
    @Column(length = 500) private String reason;
    private Integer segments;
    @Column(nullable = false) @Builder.Default private int attempts = 0;
    @Column(name = "last_attempt_at") private Instant lastAttemptAt;
    @Column(name = "sent_at") private Instant sentAt;
}
