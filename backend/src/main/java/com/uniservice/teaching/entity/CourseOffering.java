package com.uniservice.teaching.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/** A catalogue course taught in one semester: its lecturers with their share of the hours, and its weekly slots. */
@Entity
@Table(name = "teaching_offerings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CourseOffering extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "semester_id") private Semester semester;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "course_id") private TeachingCourse course;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "coordinator_id") private StaffProfile coordinator;

    @OneToMany(mappedBy = "offering", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<OfferingLecturer> lecturers = new ArrayList<>();

    @OneToMany(mappedBy = "offering", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<TimetableSlot> slots = new ArrayList<>();
}
