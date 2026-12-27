package com.uniservice.feedback360.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "feedback360_rounds")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackRound extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(name = "opens_on", nullable = false) private LocalDate opensOn;
    @Column(name = "closes_on", nullable = false) private LocalDate closesOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private RoundStatus status = RoundStatus.OPEN;

    @OneToMany(mappedBy = "round", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<FeedbackQuestion> questions = new ArrayList<>();
}
