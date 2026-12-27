package com.uniservice.academic.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A publication recorded by a staff member. {@code category} is one of JOURNAL, BOOK, BOOK_CHAPTER, CONFERENCE,
 * PATENT or OTHER. The authors in order, and which of them are university staff, are kept in the research package
 * ({@code PublicationAuthor}); the research office's verification and the owner's choice to show a verified entry on
 * their profile are kept here.
 */
@Entity
@Table(name = "academic_publications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AcademicPublication extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(name = "journal_publisher", length = 200)
    private String journalPublisher;

    @Column(name = "year_published", nullable = false)
    private Integer yearPublished;

    @Column(name = "doi_isbn", length = 100)
    private String doiIsbn;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(name = "impact_factor", precision = 5, scale = 2)
    private BigDecimal impactFactor;

    @Column(name = "document_url", length = 500)
    private String documentUrl;

    @Column(length = 50)
    private String volume;

    @Column(length = 50)
    private String issue;

    @Column(length = 50)
    private String pages;

    @Column(length = 500)
    private String url;

    @Column(name = "indexed_scopus", nullable = false)
    private boolean indexedScopus;

    @Column(name = "indexed_wos", nullable = false)
    private boolean indexedWos;

    @Column(name = "indexed_other", length = 100)
    private String indexedOther;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by_name", length = 200)
    private String verifiedByName;

    @Column(name = "show_on_profile", nullable = false)
    private boolean showOnProfile;

    public boolean isVerified() {
        return verifiedAt != null;
    }
}
