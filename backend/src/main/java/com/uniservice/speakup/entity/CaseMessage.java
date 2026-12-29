package com.uniservice.speakup.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** A message between the reporter and the case handler. {@code author} is null when the reporter wrote it. */
@Entity
@Table(name = "speakup_messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CaseMessage extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "case_id", nullable = false) private SpeakUpCase speakUpCase;
    @Column(name = "from_reporter", nullable = false) private boolean fromReporter;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "author_user_id") private User author;
    @Column(nullable = false, length = 4000) private String body;
}
