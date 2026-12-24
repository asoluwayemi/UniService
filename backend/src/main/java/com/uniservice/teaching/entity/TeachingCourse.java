package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

/** A course in a department's catalogue, with the contact hours it needs each week. */
@Entity
@Table(name = "teaching_courses")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TeachingCourse extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "department_id") private OrgUnit department;
    @Column(nullable = false, length = 20) private String code;
    @Column(nullable = false, length = 200) private String title;
    @Column(name = "credit_units", nullable = false) private int creditUnits;
    @Column(nullable = false) private int level;
    @Column(name = "lecture_hours", nullable = false) private int lectureHours;
    @Column(name = "tutorial_hours", nullable = false) private int tutorialHours;
    @Column(name = "practical_hours", nullable = false) private int practicalHours;
    @Column(name = "expected_class_size", nullable = false) private int expectedClassSize;
    @Column(nullable = false) @Builder.Default private boolean active = true;

    public int weeklyHours() { return lectureHours + tutorialHours + practicalHours; }
}
