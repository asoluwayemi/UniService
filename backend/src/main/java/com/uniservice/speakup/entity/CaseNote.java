package com.uniservice.speakup.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** An internal note by a case handler. Never shown to the reporter. */
@Entity
@Table(name = "speakup_notes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CaseNote extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "case_id", nullable = false) private SpeakUpCase speakUpCase;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "author_user_id", nullable = false) private User author;
    @Column(nullable = false, length = 4000) private String body;
}
