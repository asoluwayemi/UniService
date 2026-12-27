package com.uniservice.research.entity;

import com.uniservice.academic.entity.AcademicPublication;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

/** One author of a publication, in order (1-based). {@code staffProfile} is set when the author is university staff. */
@Entity
@Table(name = "academic_publication_authors")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PublicationAuthor extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "publication_id") private AcademicPublication publication;
    @Column(nullable = false) private int position;
    @Column(nullable = false, length = 200) private String name;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    /** The linked co-author's own choice to show this (once verified) on their profile. */
    @Column(name = "show_on_profile", nullable = false) private boolean showOnProfile;
}
