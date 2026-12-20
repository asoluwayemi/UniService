package com.uniservice.letters.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** A letter HR can issue. Addressee and body may hold {{placeholders}} filled from the staff record. */
@Entity
@Table(name = "letter_templates")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LetterTemplate extends BaseEntity {
    @Column(nullable = false, length = 40, unique = true) private String code;
    @Column(nullable = false, length = 120) private String name;
    @Column(nullable = false, length = 200) private String heading;
    @Column(length = 500) private String addressee;
    @Column(nullable = false, columnDefinition = "TEXT") private String body;
    @Column(nullable = false, length = 60) @Builder.Default private String closing = "Yours faithfully,";
    /** Staff may ask for this letter themselves. */
    @Column(name = "self_service", nullable = false) @Builder.Default private boolean selfService = false;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
