package com.uniservice.property.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One piece of university property in the register. */
@Entity
@Table(name = "property_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PropertyItem extends BaseEntity {
    @Column(name = "tag_number", nullable = false, unique = true, length = 50) private String tagNumber;
    @Column(nullable = false, length = 150) private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private PropertyCategory category;
    @Column(name = "serial_number", length = 100) private String serialNumber;
    @Column(length = 1000) private String description;
    @Enumerated(EnumType.STRING) @Column(name = "item_condition", nullable = false, length = 20) private PropertyCondition condition;
    @Column(length = 150) private String location;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "org_unit_id") private OrgUnit orgUnit;
    @Column(name = "purchase_date") private LocalDate purchaseDate;
    @Column(name = "purchase_value", precision = 14, scale = 2) private BigDecimal purchaseValue;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private PropertyStatus status = PropertyStatus.IN_STORE;
}
