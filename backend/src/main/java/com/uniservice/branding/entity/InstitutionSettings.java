package com.uniservice.branding.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The university's branding. There is only ever one row, with id 1. */
@Entity
@Table(name = "institution_settings")
@Getter @Setter @NoArgsConstructor
public class InstitutionSettings {
    public static final long SINGLETON_ID = 1L;

    @Id private Long id = SINGLETON_ID;
    @Column(nullable = false, length = 150) private String name;
    @Column(name = "short_name", nullable = false, length = 30) private String shortName;
    @Column(length = 200) private String tagline;
    @Column(name = "primary_color", nullable = false, length = 7) private String primaryColor;
    @Column(length = 300) private String address;
    @Column(name = "contact_email", length = 150) private String contactEmail;
    @Column(length = 200) private String website;

    @Basic(fetch = FetchType.LAZY)
    @Column(columnDefinition = "bytea")
    private byte[] logo;
    @Column(name = "logo_content_type", length = 50) private String logoContentType;
    @Column(name = "logo_updated_at") private Instant logoUpdatedAt;

    @Column(name = "updated_at") private Instant updatedAt;
    @Column(name = "updated_by") private String updatedBy;
}
