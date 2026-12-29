package com.uniservice.onboarding.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

/** One entry of a template's welcome pack: an uploaded document or a link. */
@Entity
@Table(name = "onboarding_pack_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OnboardingPackItem extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "template_id", nullable = false)
    private OnboardingTemplate template;
    @Column(nullable = false, length = 200) private String title;
    @Column(length = 1000) private String url;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "document_id") private StoredDocument document;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
}
