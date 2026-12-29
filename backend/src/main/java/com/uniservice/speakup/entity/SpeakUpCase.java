package com.uniservice.speakup.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * A grievance or whistleblowing report. For an anonymous report {@code reporter} is null and only a hash of the
 * reporter's access code is kept, so nothing in the database leads back to their account.
 */
@Entity
@Table(name = "speakup_cases")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SpeakUpCase extends BaseEntity {
    @Column(nullable = false, unique = true, length = 20) private String reference;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private CaseKind kind;
    @Column(nullable = false) private boolean anonymous;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "reporter_user_id") private User reporter;
    @Column(name = "access_code_hash", length = 64) private String accessCodeHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private SpeakUpCategory category;
    @Column(nullable = false, length = 200) private String subject;
    @Column(nullable = false, length = 8000) private String description;
    @Column(name = "other_people", length = 1000) private String otherPeople;
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "speakup_case_people", joinColumns = @JoinColumn(name = "case_id"), inverseJoinColumns = @JoinColumn(name = "user_id"))
    @Builder.Default private Set<User> namedPeople = new HashSet<>();
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private SpeakUpStatus status = SpeakUpStatus.RECEIVED;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "handler_user_id") private User handler;
    @Column(name = "assigned_at") private Instant assignedAt;
    /** True when something from the reporter (the report itself or a message) has not been answered yet. */
    @Column(name = "awaiting_handler", nullable = false) @Builder.Default private boolean awaitingHandler = true;
    @Column(length = 4000) private String outcome;
    @Column(name = "closed_at") private Instant closedAt;

    public boolean names(User user) {
        return user != null && namedPeople.stream().anyMatch(u -> u.getId().equals(user.getId()));
    }

    public boolean reportedBy(User user) {
        return user != null && reporter != null && reporter.getId().equals(user.getId());
    }

    public boolean handledBy(User user) {
        return user != null && handler != null && handler.getId().equals(user.getId());
    }
}
