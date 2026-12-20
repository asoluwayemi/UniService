package com.uniservice.documents.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "staff_documents")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StaffDocument extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", nullable = false)
    private StaffProfile staffProfile;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "stored_document_id", nullable = false)
    private StoredDocument storedDocument;
    @Enumerated(EnumType.STRING) @Column(name = "doc_type", nullable = false, length = 30) private DocumentType docType;
    @Column(nullable = false, length = 200) private String title;
    @Column(name = "expiry_date") private LocalDate expiryDate;
}
