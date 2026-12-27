package com.uniservice.welfare.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** The standard welfare payment HR has set for one type of event. */
@Entity
@Table(name = "welfare_amounts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WelfareAmount extends BaseEntity {
    @Enumerated(EnumType.STRING) @Column(name = "welfare_type", nullable = false, length = 30, unique = true) private WelfareType welfareType;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
}
