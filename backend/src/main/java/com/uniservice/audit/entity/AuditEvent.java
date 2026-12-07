package com.uniservice.audit.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One state-changing API request: who did it, what they called and whether it succeeded. No request bodies are stored. */
@Entity
@Table(name = "audit_events")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuditEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "occurred_at", nullable = false) private Instant occurredAt;
    @Column(nullable = false) private String actor;
    @Column(name = "http_method", nullable = false, length = 10) private String httpMethod;
    @Column(nullable = false, length = 500) private String path;
    @Column(nullable = false) private int status;
    @Column(name = "ip_address", length = 64) private String ipAddress;
}
