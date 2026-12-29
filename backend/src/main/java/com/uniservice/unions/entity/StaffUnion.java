package com.uniservice.unions.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.util.EnumSet;
import java.util.Set;

/** A staff union or association, and which staff categories may join it. */
@Entity
@Table(name = "staff_unions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StaffUnion extends BaseEntity {
    @Column(nullable = false, length = 20) private String code;
    @Column(nullable = false, length = 150) private String name;
    @Convert(converter = StaffCategorySetConverter.class)
    @Column(name = "covered_categories", nullable = false, length = 100)
    @Builder.Default private Set<StaffCategory> coveredCategories = EnumSet.noneOf(StaffCategory.class);
    /** Where dues are paid over to, e.g. bank and account, shown on the remittance report. */
    @Column(name = "remittance_details", length = 255) private String remittanceDetails;
    @Column(nullable = false) @Builder.Default private boolean active = true;

    public boolean covers(StaffCategory category) {
        return category != null && coveredCategories.contains(category);
    }
}
